package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.example.shopping.domain.order.entity.Order;
import com.example.shopping.domain.order.service.OrderMaintenanceScheduler;
import com.example.shopping.domain.payment.gateway.BankAccountVerifier;
import com.example.shopping.domain.payment.gateway.PaymentGateway;
import com.example.shopping.domain.payment.gateway.PgPayment;
import com.example.shopping.domain.payment.gateway.PgPayment.PgStatus;
import com.example.shopping.domain.payment.gateway.PgRejectedException;
import com.example.shopping.domain.payment.gateway.PgUnavailableException;
import com.example.shopping.domain.payment.gateway.PgVirtualAccount;
import com.example.shopping.domain.payment.gateway.RefundAccount;
import com.example.shopping.domain.payment.gateway.RefundBank;
import com.example.shopping.domain.product.entity.ProductSku;
import com.example.shopping.domain.product.repository.ProductSkuRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.monitoring.OperatorAlerts;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

/** 주문·결제·취소 흐름. 실제 PG 대신 가짜 PaymentGateway를 끼워 PG의 응답 상황별 처리를 검증한다. */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:orders;MODE=MySQL",
		"app.alert.emails=ops@eum-shopping.test, dev@eum-shopping.test"})
@Import(RecordingEmailSender.Config.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class OrderPaymentTests {

	private static final String PAYMENT_KEY = "pay-key-0001";

	// 주문은 실제로 있는 회원만 만들 수 있으므로(FK 제약) 테스트마다 회원 두 명을 만들어 둔다.
	private long buyer;
	private long other;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private OrderMaintenanceScheduler scheduler;

	@Autowired
	private ProductSkuRepository productSkuRepository;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private OperatorAlerts operatorAlerts;

	@Autowired
	private RecordingEmailSender emails;

	@MockitoBean
	private PaymentGateway paymentGateway;

	@MockitoBean
	private BankAccountVerifier bankAccountVerifier;

	@BeforeEach
	void createMembers() {
		createSchedulerLocks();
		buyer = insertMember();
		other = insertMember();
	}

	private void createSchedulerLocks() {
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS scheduler_lock (
					lock_name VARCHAR(100) PRIMARY KEY,
					lock_until TIMESTAMP(6) NOT NULL,
					lock_owner VARCHAR(36),
					last_order_id BIGINT NOT NULL DEFAULT 0
				)
				""");
		jdbcTemplate.update("DELETE FROM scheduler_lock");
		jdbcTemplate.update("""
				INSERT INTO scheduler_lock (lock_name, lock_until, lock_owner, last_order_id)
				VALUES
					('reconcileStuckPayments', DATEADD(SECOND, -1, CURRENT_TIMESTAMP), NULL, 0),
					('reconcileStuckCancellations', DATEADD(SECOND, -1, CURRENT_TIMESTAMP), NULL, 0),
					('purgeExpiredRefreshTokens', DATEADD(SECOND, -1, CURRENT_TIMESTAMP), NULL, 0),
					('reconcileWaitingDeposits', DATEADD(SECOND, -1, CURRENT_TIMESTAMP), NULL, 0)
				""");
	}

	@Test
	void 배송비는_상품합계_기준으로_계산되어_주문상세에_저장되고_할인은_없다() throws Exception {
		long[] prices = {99999, 100000, 100001};
		long[] shippingFees = {5000, 0, 0};
		long[] totals = {104999, 100000, 100001};
		for (int i = 0; i < prices.length; i++) {
			jdbcTemplate.update("delete from cart_item where member_id = ?", buyer);
			String orderNo = createOrder(buyer,
					insertProductWithSku("가격 정책 테스트 " + i, prices[i], true, 5), 1);
			mockMvc.perform(get("/api/v1/orders/{orderNo}", orderNo).with(member(buyer)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.data.itemAmount").value(prices[i]))
					.andExpect(jsonPath("$.data.discountAmount").value(0))
					.andExpect(jsonPath("$.data.shippingFee").value(shippingFees[i]))
					.andExpect(jsonPath("$.data.totalAmount").value(totals[i]));
		}
	}

	@Test
	void 제주와_도서산간_배송지는_추가_배송비를_켰을_때만_받고_무료배송이어도_받는다() throws Exception {
		long adminId = 900L;
		long sku = insertProductWithSku("안전화", 30000, true, 20);
		// 켜기 전에는 지역만 알려 주고 추가 배송비는 0이다.
		mockMvc.perform(get("/api/v1/shipping-policy/remote-area").param("zipCode", "63000").with(anonymous()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.area").value("JEJU"))
				.andExpect(jsonPath("$.data.extraFee").value(0));

		mockMvc.perform(put("/api/v1/admin/shipping-policy").with(admin(adminId))
						.contentType(MediaType.APPLICATION_JSON).content("""
								{"shippingFee":3000,"freeShippingThreshold":50000,"remoteAreaFeeEnabled":true,
								 "jejuExtraFee":3000,"islandExtraFee":5000,"islandZipRanges":"40200-40240, 23100",
								 "returnShippingFee":6000,"exchangeShippingFee":7000,"combineReturnShipping":false}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.islandZipRanges").value("40200-40240,23100"))
				.andExpect(jsonPath("$.data.returnShippingFee").value(6000))
				.andExpect(jsonPath("$.data.exchangeShippingFee").value(7000))
				.andExpect(jsonPath("$.data.combineReturnShipping").value(false));
		// 기본 배송비·무료배송 기준만 보내는 예전 화면이 저장해도 추가 배송비는 그대로다.
		mockMvc.perform(put("/api/v1/admin/shipping-policy").with(admin(adminId))
						.contentType(MediaType.APPLICATION_JSON).content("{\"shippingFee\":3000,\"freeShippingThreshold\":50000}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.remoteAreaFeeEnabled").value(true))
				.andExpect(jsonPath("$.data.jejuExtraFee").value(3000));
		mockMvc.perform(get("/api/v1/shipping-policy").with(anonymous()))
				.andExpect(jsonPath("$.data.islandExtraFee").value(5000));

		mockMvc.perform(get("/api/v1/shipping-policy/remote-area").param("zipCode", "40210").with(anonymous()))
				.andExpect(jsonPath("$.data.area").value("ISLAND"))
				.andExpect(jsonPath("$.data.extraFee").value(5000));
		mockMvc.perform(get("/api/v1/shipping-policy/remote-area").param("zipCode", "06236").with(anonymous()))
				.andExpect(jsonPath("$.data.area").value("NONE"))
				.andExpect(jsonPath("$.data.extraFee").value(0));
		mockMvc.perform(get("/api/v1/shipping-policy/remote-area").param("zipCode", "1234").with(anonymous()))
				.andExpect(status().isBadRequest());

		// 제주: 30,000원 1개 → 배송비 3,000 + 제주 추가 3,000
		String jeju = createOrderTo(buyer, sku, 1, "63100");
		mockMvc.perform(get("/api/v1/orders/{orderNo}", jeju).with(member(buyer)))
				.andExpect(jsonPath("$.data.shippingFee").value(6000))
				.andExpect(jsonPath("$.data.remoteAreaFee").value(3000))
				.andExpect(jsonPath("$.data.totalAmount").value(36000));
		// 무료배송(60,000원)이어도 도서산간 추가 배송비는 받는다.
		String island = createOrderTo(buyer, sku, 2, "23100");
		mockMvc.perform(get("/api/v1/orders/{orderNo}", island).with(member(buyer)))
				.andExpect(jsonPath("$.data.shippingFee").value(5000))
				.andExpect(jsonPath("$.data.remoteAreaFee").value(5000))
				.andExpect(jsonPath("$.data.totalAmount").value(65000));
		String normal = createOrderTo(buyer, sku, 2, "06236");
		mockMvc.perform(get("/api/v1/orders/{orderNo}", normal).with(member(buyer)))
				.andExpect(jsonPath("$.data.shippingFee").value(0))
				.andExpect(jsonPath("$.data.remoteAreaFee").value(0));

		// 범위의 시작이 끝보다 크거나 형식이 틀리면 저장하지 않는다.
		for (String ranges : new String[] { "40240-40200", "4020-4024", "abc" }) {
			mockMvc.perform(put("/api/v1/admin/shipping-policy").with(admin(adminId))
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"shippingFee\":3000,\"islandZipRanges\":\"%s\"}".formatted(ranges)))
					.andExpect(status().isBadRequest());
		}
	}

	/** 배송지 우편번호만 바꿔 주문을 만든다(#254). */
	private String createOrderTo(long memberId, long skuId, int quantity, String zipCode) throws Exception {
		String delivery = DELIVERY.replace("\"06236\"", "\"" + zipCode + "\"");
		String body = mockMvc.perform(post("/api/v1/orders").with(member(memberId))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"items\":" + items(skuId, quantity) + ",\"delivery\":" + delivery + "}"))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.data.orderNo");
	}

	@Test
	void 관리자가_바꾼_배송비_정책은_장바구니와_새_주문에만_적용된다() throws Exception {
		long adminId = 900L;
		long helmetSku = insertProductWithSku("안전모", 30000, true, 10);
		String before = createOrder(buyer, helmetSku, 2);

		// 아직 정하지 않았으면 기본값(10만 원 미만 배송비 5,000원)을 보여 준다. 고객 화면용 조회는 로그인 없이 된다.
		mockMvc.perform(get("/api/v1/admin/shipping-policy").with(admin(adminId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.shippingFee").value(5000))
				.andExpect(jsonPath("$.data.freeShippingThreshold").value(100000))
				.andExpect(jsonPath("$.data.updatedAt").doesNotExist());

		mockMvc.perform(put("/api/v1/admin/shipping-policy").with(admin(adminId))
						.contentType(MediaType.APPLICATION_JSON).content("""
								{"shippingFee":3000,"freeShippingThreshold":50000}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.shippingFee").value(3000))
				.andExpect(jsonPath("$.data.freeShippingThreshold").value(50000));
		mockMvc.perform(get("/api/v1/shipping-policy").with(anonymous()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.shippingFee").value(3000))
				.andExpect(jsonPath("$.data.freeShippingThreshold").value(50000));
		// 주문서 선택지도 바뀐 정책을 따르고, 결제 수단은 서버가 처리할 수 있는 것만 준다.
		mockMvc.perform(get("/api/v1/checkout/options").with(anonymous()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.shippingFee").value(3000))
				.andExpect(jsonPath("$.data.freeShippingThreshold").value(50000))
				.andExpect(jsonPath("$.data.freeShippingScope").value("all"))
				.andExpect(jsonPath("$.data.baseFeeMode").value("customer"))
				.andExpect(jsonPath("$.data.deliveryRequests[0].id").value("call"))
				.andExpect(jsonPath("$.data.shippingMethods[0].id").value("standard"))
				.andExpect(jsonPath("$.data.paymentMethods[*].id")
						.value(contains("creditCard", "bankTransfer", "virtualAccount", "mobile")));

		// 장바구니 예상 금액과 새 주문은 바뀐 정책을 따른다. (30,000원 1개는 배송비, 2개는 무료배송)
		jdbcTemplate.update("delete from cart_item where member_id = ?", buyer);
		addToCart(buyer, helmetSku, 1);
		mockMvc.perform(get("/api/v1/cart").with(member(buyer)))
				.andExpect(jsonPath("$.data.shippingFee").value(3000))
				.andExpect(jsonPath("$.data.paymentAmount").value(33000));
		String after = createOrder(buyer, helmetSku, 2);
		mockMvc.perform(get("/api/v1/orders/{orderNo}", after).with(member(buyer)))
				.andExpect(jsonPath("$.data.shippingFee").value(0))
				.andExpect(jsonPath("$.data.totalAmount").value(60000));
		// 이미 만든 주문의 금액은 그대로다.
		mockMvc.perform(get("/api/v1/orders/{orderNo}", before).with(member(buyer)))
				.andExpect(jsonPath("$.data.shippingFee").value(5000))
				.andExpect(jsonPath("$.data.totalAmount").value(65000));

		// 무료배송 기준을 비우면 금액과 관계없이 배송비를 받는다.
		mockMvc.perform(put("/api/v1/admin/shipping-policy").with(admin(adminId))
						.contentType(MediaType.APPLICATION_JSON).content("{\"shippingFee\":3000}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.freeShippingThreshold").doesNotExist());
		jdbcTemplate.update("delete from cart_item where member_id = ?", buyer);
		addToCart(buyer, helmetSku, 5);
		mockMvc.perform(get("/api/v1/cart").with(member(buyer)))
				.andExpect(jsonPath("$.data.shippingFee").value(3000))
				.andExpect(jsonPath("$.data.paymentAmount").value(153000));

		// 잘못된 값과 일반 회원의 변경은 거절한다.
		for (String body : new String[] { "{\"shippingFee\":-1}", "{}", "{\"shippingFee\":3000,\"freeShippingThreshold\":0}",
				"{\"shippingFee\":1000001}" }) {
			mockMvc.perform(put("/api/v1/admin/shipping-policy").with(admin(adminId))
							.contentType(MediaType.APPLICATION_JSON).content(body))
					.andExpect(status().isBadRequest());
		}
		mockMvc.perform(put("/api/v1/admin/shipping-policy").with(member(buyer))
						.contentType(MediaType.APPLICATION_JSON).content("{\"shippingFee\":0}"))
				.andExpect(status().isForbidden());
	}

	// ───────── 주문 생성 ─────────

	@Test
	void 요청에_담은_품목과_배송지로_서버가_계산한_금액의_주문을_만들고_재고를_잡아_둔다() throws Exception {
		long helmetSku = insertProductWithSku("안전모", 30000, true, 5);
		long hiddenSku = insertProductWithSku("견적 전용 장비", 987654, false, 5);
		long vestSku = insertProductWithSku("안전 조끼", 20000, true, 5);
		// 장바구니에 무엇이 담겨 있든 주문은 요청에 담은 품목으로만 만든다.
		addToCart(buyer, vestSku, 1);

		// 금액 미표시 상품이 섞여 있으면 주문 전체를 거절하고 재고도 잡지 않는다.
		postOrder(buyer, null, items(helmetSku, 2, hiddenSku, 1))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PRICE_HIDDEN_PRODUCT"));
		assertThat(stockOf(helmetSku)).isEqualTo(5);

		String body = postOrder(buyer, "key-1", items(helmetSku, 2))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.amount").value(65000))
				.andExpect(jsonPath("$.data.orderName").value("안전모"))
				.andReturn().getResponse().getContentAsString();
		String orderNo = JsonPath.read(body, "$.data.orderNo");

		assertThat(stockOf(helmetSku)).isEqualTo(3);
		assertThat(stockOf(hiddenSku)).isEqualTo(5);
		assertThat(stockOf(vestSku)).isEqualTo(5);

		// 주문 버튼을 두 번 눌러도(같은 키) 주문은 하나이고 재고도 한 번만 줄어든다.
		postOrder(buyer, "key-1", items(helmetSku, 2))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.orderNo").value(orderNo));
		assertThat(stockOf(helmetSku)).isEqualTo(3);

		mockMvc.perform(get("/api/v1/orders/{orderNo}", orderNo).with(member(buyer)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PENDING"))
				.andExpect(jsonPath("$.data.items.length()").value(1))
				.andExpect(jsonPath("$.data.items[0].orderPrice").value(30000))
				.andExpect(jsonPath("$.data.shippingAddress.recipient").value("홍길동"))
				.andExpect(jsonPath("$.data.shippingAddress.recipientPhone").value("01012345678"))
				.andExpect(content().string(not(containsString("987654"))));
		mockMvc.perform(get("/api/v1/orders").with(member(buyer)))
				.andExpect(jsonPath("$.data.totalElements").value(1));
	}

	@Test
	void 같은_멱등_키로_본문을_바꿔_다시_보내도_처음_주문을_그대로_돌려주고_키는_회원마다_따로_본다() throws Exception {
		long helmetSku = insertProductWithSku("안전모", 30000, true, 5);
		long vestSku = insertProductWithSku("안전 조끼", 20000, true, 5);
		String body = postOrder(buyer, "retry-key", items(helmetSku, 1))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		String orderNo = JsonPath.read(body, "$.data.orderNo");
		long amount = ((Number) JsonPath.read(body, "$.data.amount")).longValue();

		// 품목과 수량이 달라도 새 주문을 만들지 않고 처음 주문(금액 포함)을 그대로 돌려준다(#265, 지금 동작).
		postOrder(buyer, "retry-key", items(vestSku, 2))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.orderNo").value(orderNo))
				.andExpect(jsonPath("$.data.amount").value(amount));
		assertThat(stockOf(helmetSku)).isEqualTo(4);
		assertThat(stockOf(vestSku)).isEqualTo(5);

		// 다른 회원이 같은 키를 쓰면 그 회원의 주문이 새로 생긴다.
		postOrder(other, "retry-key", items(vestSku, 2))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.orderNo").value(not(orderNo)));
		assertThat(stockOf(vestSku)).isEqualTo(3);
	}

	@Test
	void 재고가_모자라거나_판매하지_않거나_요청이_잘못되면_주문을_거절한다() throws Exception {
		long scarceSku = insertProductWithSku("안전화", 50000, true, 1);
		long hiddenProductSku = insertProductWithSku("비공개 장비", 50000, true, 5);
		jdbcTemplate.update("update product set status = 'HIDDEN' where id = (select product_id from product_sku where id = ?)",
				hiddenProductSku);

		postOrder(buyer, null, items(scarceSku, 2))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("OUT_OF_STOCK"));
		assertThat(stockOf(scarceSku)).isEqualTo(1);
		postOrder(buyer, null, items(hiddenProductSku, 1))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PRODUCT_NOT_ON_SALE"));
		postOrder(buyer, null, items(999_999, 1))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SKU_NOT_FOUND"));

		// 같은 옵션 중복, 빈 품목, 배송지 없음·형식 오류
		postOrder(buyer, null, items(scarceSku, 1, scarceSku, 1)).andExpect(status().isBadRequest());
		postOrder(buyer, null, "[]").andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/v1/orders").with(member(buyer)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"items\":" + items(scarceSku, 1) + "}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/v1/orders").with(member(buyer)).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"items":%s,"delivery":{"recipient":"홍길동","recipientPhone":"전화","zipCode":"123","address":""}}
								""".formatted(items(scarceSku, 1))))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/v1/orders").with(member(buyer))).andExpect(status().isBadRequest());
		assertThat(stockOf(scarceSku)).isEqualTo(1);
	}

	@Test
	void 결제하지_않은_주문을_두고_다시_주문하면_이전_주문은_만료되고_잡아_둔_재고가_풀린다() throws Exception {
		long sku = insertProductWithSku("안전모", 30000, true, 5);
		String othersOrder = createOrder(other, sku, 1);
		String first = createOrder(buyer, sku, 2);
		assertThat(stockOf(sku)).isEqualTo(2);

		// 결제하지 않고 주문만 다시 만든다. (주문을 반복해 재고를 묶어 두려는 시도)
		String body = postOrder(buyer, null, items(sku, 2))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		String second = JsonPath.read(body, "$.data.orderNo");

		assertThat(statusOf(first)).isEqualTo("EXPIRED");
		assertThat(statusOf(second)).isEqualTo("PENDING");
		assertThat(statusOf(othersOrder)).isEqualTo("PENDING");
		assertThat(stockOf(sku)).isEqualTo(2);
	}

	@Test
	void 금액이_0원인_주문과_정지된_회원의_주문은_만들_수_없다() throws Exception {
		long freeSku = insertProductWithSku("무료 샘플", 0, true, 5);

		postOrder(buyer, null, items(freeSku, 1))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ORDER_AMOUNT_INVALID"));
		assertThat(stockOf(freeSku)).isEqualTo(5);

		jdbcTemplate.update("update member set status = 'SUSPENDED' where id = ?", buyer);
		entityManager.clear();
		postOrder(buyer, null, items(freeSku, 1))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
	}

	@Test
	void 수량_제한_없이_재고만큼_주문할_수_있다() throws Exception {
		long sku = insertProductWithSku("코팅 장갑", 1500, true, 500);

		String orderNo = createOrder(buyer, sku, 300);

		assertThat(jdbcTemplate.queryForObject("select total_amount from orders where order_no = ?", Long.class,
				orderNo)).isEqualTo(450_000);
		assertThat(stockOf(sku)).isEqualTo(200);
	}

	@Test
	void 결제_금액이_상한을_넘거나_계산이_long_범위를_넘으면_주문을_만들지_않는다() throws Exception {
		long expensive = insertProductWithSku("고가 장비", Order.MAX_TOTAL_AMOUNT, true, 5);

		postOrder(buyer, null, items(expensive, 2))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("ORDER_AMOUNT_TOO_LARGE"));
		assertThat(stockOf(expensive)).isEqualTo(5);

		// 1조 원 × 10억 개는 long 범위를 넘는다. 장바구니 금액은 음수로 뒤집히지 않고, 주문은 거절된다.
		long huge = insertProductWithSku("대량 재고 장비", Order.MAX_TOTAL_AMOUNT, true, ProductSku.MAX_STOCK);
		addToCart(other, huge, ProductSku.MAX_STOCK);
		mockMvc.perform(get("/api/v1/cart").with(member(other)))
				.andExpect(jsonPath("$.data.items[0].amount").value(Long.MAX_VALUE))
				.andExpect(jsonPath("$.data.totalAmount").value(Long.MAX_VALUE));
		postOrder(other, null, items(huge, ProductSku.MAX_STOCK))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("ORDER_AMOUNT_TOO_LARGE"));
		assertThat(stockOf(huge)).isEqualTo(ProductSku.MAX_STOCK);
	}

	@Test
	void 남의_주문은_조회도_결제도_취소도_할_수_없고_없는_주문처럼_응답한다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 1);

		mockMvc.perform(get("/api/v1/orders/{orderNo}", orderNo).with(member(other)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
		confirm(other, orderNo, 35000)
				.andExpect(status().isNotFound());
		mockMvc.perform(post("/api/v1/orders/{orderNo}/cancel", orderNo).with(member(other)))
				.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/v1/orders").with(member(other)))
				.andExpect(jsonPath("$.data.totalElements").value(0));
		verify(paymentGateway, never()).confirm(anyString(), anyString(), anyLong());
	}

	// ───────── 결제 승인 ─────────

	@Test
	void 결제를_승인하면_결제완료가_되고_장바구니에서_빠지며_같은_요청이_다시_와도_한_번만_승인한다() throws Exception {
		long helmetSku = insertProductWithSku("안전모", 30000, true, 5);
		long hiddenSku = insertProductWithSku("견적 전용 장비", 500000, false, 5);
		addToCart(buyer, hiddenSku, 1);
		String orderNo = createOrder(buyer, helmetSku, 2);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 65000)).thenReturn(pg(orderNo, PgStatus.DONE, 65000));

		confirm(buyer, orderNo, 65000)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PAID"))
				.andExpect(jsonPath("$.data.payment.method").value("CARD"))
				.andExpect(jsonPath("$.data.payment.approvedAmount").value(65000))
				.andExpect(jsonPath("$.data.paidAt").isNotEmpty());

		// 결제한 수량만큼 누적 판매 수량(인기순 기준)이 오른다.
		assertThat(salesCountOf(helmetSku)).isEqualTo(2);
		assertThat(salesCountOf(hiddenSku)).isZero();

		// 결제한 품목만 장바구니에서 빠지고 금액 미표시 상품은 남는다.
		mockMvc.perform(get("/api/v1/cart").with(member(buyer)))
				.andExpect(jsonPath("$.data.items.length()").value(1))
				.andExpect(jsonPath("$.data.items[0].status").value("PRICE_HIDDEN"));

		// 결제 완료 화면 새로고침
		confirm(buyer, orderNo, 65000)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PAID"));
		verify(paymentGateway, times(1)).confirm(anyString(), anyString(), anyLong());
	}

	@Test
	void 요청_금액이_주문_금액과_다르면_PG를_호출하지_않고_거절한다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 2);

		confirm(buyer, orderNo, 100)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PAYMENT_AMOUNT_MISMATCH"));

		verify(paymentGateway, never()).confirm(anyString(), anyString(), anyLong());
		assertThat(statusOf(orderNo)).isEqualTo("PENDING");
	}

	@Test
	void PG가_승인한_금액이_주문_금액과_다르면_바로_환불하고_실패_처리한다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 2);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 65000)).thenReturn(pg(orderNo, PgStatus.DONE, 100));

		confirm(buyer, orderNo, 65000)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PAYMENT_AMOUNT_MISMATCH"));

		verify(paymentGateway).cancel(eq(PAYMENT_KEY), anyString(), anyString());
		assertThat(statusOf(orderNo)).isEqualTo("PENDING");
		assertThat(jdbcTemplate.queryForObject("select count(*) from payment", Long.class)).isZero();
	}

	@Test
	void 보정_중_PG_승인_금액이_주문과_다르면_담당자_모두에게_메일로_알리고_반복해서_보내지_않는다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 1);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 35000)).thenThrow(new PgUnavailableException("timeout", null));
		confirm(buyer, orderNo, 35000).andExpect(status().isAccepted());
		jdbcTemplate.update("update orders set updated_at = ?", LocalDateTime.now().minusMinutes(10));
		entityManager.clear();
		doReturn(Optional.of(pg(orderNo, PgStatus.DONE, 100))).when(paymentGateway).findByOrderNo(orderNo);

		scheduler.reconcileStuckPayments();
		operatorAlerts.sendPending();

		assertThat(emails.lastTo("ops@eum-shopping.test").subject()).contains("담당자 확인 필요");
		assertThat(emails.lastTo("ops@eum-shopping.test").text())
				.contains("pg_amount_mismatch").contains(orderNo).contains("서버 35000 / PG 100");
		assertThat(emails.lastTo("dev@eum-shopping.test").text()).contains(orderNo);

		// 1분마다 도는 보정 작업이 같은 주문을 다시 올려도 메일을 또 보내지 않는다.
		emails.clear();
		scheduler.reconcileStuckPayments();
		operatorAlerts.sendPending();
		assertThat(emails.sentTo("ops@eum-shopping.test")).isEmpty();
	}

	@Test
	void 금액_불일치_결제를_자동_환불하지_못하면_담당자에게_메일로_알린다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 2);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 65000)).thenReturn(pg(orderNo, PgStatus.DONE, 100));
		when(paymentGateway.cancel(eq(PAYMENT_KEY), anyString(), anyString()))
				.thenThrow(new PgUnavailableException("timeout", null));

		confirm(buyer, orderNo, 65000).andExpect(status().isBadRequest());
		operatorAlerts.sendPending();

		assertThat(emails.lastTo("ops@eum-shopping.test").text()).contains("refund_failed").contains(PAYMENT_KEY)
				.doesNotContain("timeout");
	}

	@Test
	void PG가_다른_주문의_결제를_승인했다고_응답하면_환불하고_실패_처리한다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 1);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 35000))
				.thenReturn(pg("SOME-OTHER-ORDER", PgStatus.DONE, 35000));

		confirm(buyer, orderNo, 35000)
				.andExpect(status().is(422))
				.andExpect(jsonPath("$.code").value("PAYMENT_FAILED"));

		verify(paymentGateway).cancel(eq(PAYMENT_KEY), anyString(), anyString());
		assertThat(statusOf(orderNo)).isEqualTo("PENDING");
		assertThat(jdbcTemplate.queryForObject("select count(*) from payment", Long.class)).isZero();
	}

	@Test
	void PG가_거절하면_실패로_응답하고_다시_결제할_수_있다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 1);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 35000))
				.thenThrow(new PgRejectedException("REJECT_CARD_COMPANY", null))
				.thenReturn(pg(orderNo, PgStatus.DONE, 35000));
		when(paymentGateway.findByOrderNo(orderNo)).thenReturn(Optional.empty());

		confirm(buyer, orderNo, 35000)
				.andExpect(status().is(422))
				.andExpect(jsonPath("$.code").value("PAYMENT_FAILED"));
		assertThat(statusOf(orderNo)).isEqualTo("PENDING");

		confirm(buyer, orderNo, 35000)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PAID"));
	}

	@Test
	void PG_응답을_못_받았어도_실제로_승인됐으면_결제완료로_처리한다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 1);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 35000)).thenThrow(new PgUnavailableException("timeout", null));
		when(paymentGateway.findByOrderNo(orderNo)).thenReturn(Optional.of(pg(orderNo, PgStatus.DONE, 35000)));

		confirm(buyer, orderNo, 35000)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PAID"));
	}

	@Test
	void 승인을_기다리는_동안_보정_작업이_결제_전으로_되돌렸으면_늦게_온_승인을_다시_반영한다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 1);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 35000)).thenAnswer(invocation -> {
			jdbcTemplate.update("update orders set status = 'PENDING' where order_no = ?", orderNo);
			return pg(orderNo, PgStatus.DONE, 35000);
		});

		confirm(buyer, orderNo, 35000)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PAID"))
				.andExpect(jsonPath("$.data.payment.approvedAmount").value(35000));
		verify(paymentGateway, never()).cancel(anyString(), anyString(), anyString());
	}

	@Test
	void 승인을_기다리는_동안_주문이_만료됐으면_돈만_빠져나가지_않게_승인을_취소한다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 1);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 35000)).thenAnswer(invocation -> {
			jdbcTemplate.update("update orders set status = 'EXPIRED' where order_no = ?", orderNo);
			return pg(orderNo, PgStatus.DONE, 35000);
		});
		when(paymentGateway.cancel(PAYMENT_KEY, "주문에 결제를 반영하지 못함", "unapplied-" + orderNo))
				.thenReturn(pg(orderNo, PgStatus.CANCELED, 35000));

		confirm(buyer, orderNo, 35000)
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("PAYMENT_FAILED"));
		verify(paymentGateway).cancel(PAYMENT_KEY, "주문에 결제를 반영하지 못함", "unapplied-" + orderNo);
		assertThat(statusOf(orderNo)).isEqualTo("EXPIRED");
	}

	@Test
	void 반영하지_못한_승인을_취소하지도_못하면_확인_중으로_알린다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 1);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 35000)).thenAnswer(invocation -> {
			jdbcTemplate.update("update orders set status = 'EXPIRED' where order_no = ?", orderNo);
			return pg(orderNo, PgStatus.DONE, 35000);
		});
		when(paymentGateway.cancel(anyString(), anyString(), anyString()))
				.thenThrow(new PgUnavailableException("timeout", null));

		confirm(buyer, orderNo, 35000)
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.code").value("PAYMENT_PENDING_CONFIRMATION"));
	}

	@Test
	void PG_결과를_알_수_없으면_확인_중으로_두었다가_보정_작업이_실제_상태에_맞춘다() throws Exception {
		String paidOrder = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 1);
		String unpaidOrder = createOrder(other, insertProductWithSku("안전 조끼", 20000, true, 5), 1);
		when(paymentGateway.confirm(anyString(), anyString(), anyLong()))
				.thenThrow(new PgUnavailableException("timeout", null));
		when(paymentGateway.findByOrderNo(anyString())).thenThrow(new PgUnavailableException("timeout", null));

		confirm(buyer, paidOrder, 35000)
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("PAYMENT_PENDING_CONFIRMATION"));
		confirm(other, unpaidOrder, 25000).andExpect(status().isAccepted());
		assertThat(statusOf(paidOrder)).isEqualTo("PAYMENT_PROCESSING");

		// 확인 중인 주문에 또 승인을 요청하면 거절한다.
		confirm(buyer, paidOrder, 35000)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PAYMENT_IN_PROGRESS"));

		// 아직 5분이 지나지 않은 주문은 보정 대상이 아니다.
		scheduler.reconcileStuckPayments();
		assertThat(statusOf(paidOrder)).isEqualTo("PAYMENT_PROCESSING");

		jdbcTemplate.update("update orders set updated_at = ?", LocalDateTime.now().minusMinutes(10));
		entityManager.clear();

		// PG가 계속 응답하지 않으면 건드리지 않고 다음 주기를 기다린다.
		scheduler.reconcileStuckPayments();
		assertThat(statusOf(paidOrder)).isEqualTo("PAYMENT_PROCESSING");

		// PG 확인 결과: 한 건은 실제로 결제됐고, 한 건은 결제 기록이 없다.
		doReturn(Optional.of(pg(paidOrder, PgStatus.DONE, 35000))).when(paymentGateway).findByOrderNo(paidOrder);
		doReturn(Optional.empty()).when(paymentGateway).findByOrderNo(unpaidOrder);
		scheduler.reconcileStuckPayments();

		assertThat(statusOf(paidOrder)).isEqualTo("PAID");
		assertThat(statusOf(unpaidOrder)).isEqualTo("PENDING");
		assertThat(jdbcTemplate.queryForObject("select count(*) from payment", Long.class)).isEqualTo(1);
	}

	// ───────── 만료 ─────────

	@Test
	void 결제_기한이_지난_주문은_만료되고_잡아_둔_재고가_한_번만_돌아온다() throws Exception {
		long sku = insertProductWithSku("안전모", 30000, true, 5);
		String expiredOrder = createOrder(buyer, sku, 2);
		String freshOrder = createOrder(other, sku, 1);
		assertThat(stockOf(sku)).isEqualTo(2);

		jdbcTemplate.update("update orders set expires_at = ? where order_no = ?",
				LocalDateTime.now().minusMinutes(1), expiredOrder);
		entityManager.clear();

		scheduler.expireUnpaidOrders();
		scheduler.expireUnpaidOrders();

		assertThat(statusOf(expiredOrder)).isEqualTo("EXPIRED");
		assertThat(statusOf(freshOrder)).isEqualTo("PENDING");
		assertThat(stockOf(sku)).isEqualTo(4);

		confirm(buyer, expiredOrder, 65000)
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("ORDER_EXPIRED"));
		verify(paymentGateway, never()).confirm(anyString(), anyString(), anyLong());
	}

	@Test
	void 만료할_주문이_한_묶음보다_많아도_한_번_실행에_모두_만료한다() throws Exception {
		for (int i = 0; i < 120; i++) {
			jdbcTemplate.update("""
					insert into orders (order_no, member_id, status, total_amount, item_amount, discount_amount,
					                    shipping_fee, order_name, expires_at, version, created_at, updated_at)
					values (?, ?, 'PENDING', 10000, 10000, 0, 0, '만료 대상', ?, 0, now(), now())
					""", "EXPIRE-" + i, buyer, LocalDateTime.now().minusMinutes(1));
		}

		scheduler.expireUnpaidOrders();

		assertThat(jdbcTemplate.queryForObject("select count(*) from orders where status = 'PENDING'", Long.class))
				.isZero();
	}

	@Test
	void 가상계좌_보정_작업이_잠금을_잡고_있어도_결제_기한_만료는_처리된다() throws Exception {
		long sku = insertProductWithSku("안전모", 30000, true, 5);
		String expiredOrder = createOrder(buyer, sku, 2);
		jdbcTemplate.update("update orders set expires_at = ? where order_no = ?",
				LocalDateTime.now().minusMinutes(1), expiredOrder);
		// 다른 서버가 PG를 조회하며 가상계좌 보정 잠금을 오래 잡고 있는 상황
		jdbcTemplate.update("""
				update scheduler_lock set lock_until = ?, lock_owner = 'other-instance'
				where lock_name = 'reconcileWaitingDeposits'
				""", LocalDateTime.now().plusMinutes(10));
		entityManager.clear();

		scheduler.expireUnpaidOrders();

		assertThat(statusOf(expiredOrder)).isEqualTo("EXPIRED");
		assertThat(stockOf(sku)).isEqualTo(5);
	}

	@Test
	void 가상계좌_입금_웹훅은_PG를_재조회하고_한번만_입금완료를_반영한다() throws Exception {
		long sku = insertProductWithSku("안전모", 30000, true, 5);
		String orderNo = createOrder(buyer, sku, 1);
		LocalDateTime dueDate = LocalDateTime.now().plusDays(1);
		PgPayment waiting = virtualAccountPg(orderNo, PgStatus.WAITING_FOR_DEPOSIT, 35000, dueDate);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 35000)).thenReturn(waiting);

		confirm(buyer, orderNo, 35000)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("WAITING_DEPOSIT"))
				.andExpect(jsonPath("$.data.payment.virtualAccount.bankCode").value("004"))
				.andExpect(jsonPath("$.data.payment.virtualAccount.accountNumber").value("12345678"))
				.andExpect(jsonPath("$.data.payment.virtualAccount.customerName").value("홍길동"))
				.andExpect(jsonPath("$.data.payment.virtualAccount.dueDate").isNotEmpty())
				.andExpect(content().string(not(containsString("webhook-secret"))));
		assertThat(statusOf(orderNo)).isEqualTo("WAITING_DEPOSIT");
		assertThat(stockOf(sku)).isEqualTo(4);
		assertThat(salesCountOf(sku)).isZero();
		LocalDateTime storedDueDate = jdbcTemplate.queryForObject(
				"select expires_at from orders where order_no = ?", LocalDateTime.class, orderNo);
		assertThat(Duration.between(storedDueDate, dueDate).abs()).isLessThan(Duration.ofMinutes(1));

		PgPayment deposited = virtualAccountPg(orderNo, PgStatus.DONE, 35000, dueDate);
		when(paymentGateway.findByOrderNo(orderNo)).thenReturn(Optional.of(deposited));
		String webhook = """
				{"eventType":"DEPOSIT_CALLBACK","createdAt":"2026-10-18T12:00:00.000000",
				 "data":{"secret":"webhook-secret","status":"DONE","transactionKey":"txn-1","orderId":"%s"}}
				""".formatted(orderNo);

		for (int i = 0; i < 2; i++) {
			mockMvc.perform(post("/api/v1/payments/webhook").contentType(MediaType.APPLICATION_JSON).content(webhook))
					.andExpect(status().isOk());
		}

		assertThat(statusOf(orderNo)).isEqualTo("PAID");
		assertThat(jdbcTemplate.queryForObject("select status from payment", String.class)).isEqualTo("DONE");
		// 입금이 끝난 가상계좌는 번호 끝 4자리와 입금자명 첫 글자만 남긴다(#144).
		assertThat(jdbcTemplate.queryForObject(
				"select concat(virtual_account_number, '/', virtual_account_customer_name) from payment", String.class))
				.isEqualTo("****5678/홍**");
		assertThat(stockOf(sku)).isEqualTo(4);
		assertThat(salesCountOf(sku)).isEqualTo(1);
		verify(paymentGateway, times(2)).findByOrderNo(orderNo);
	}

	@Test
	void 가상계좌_웹훅의_secret이_다르면_입금_상태를_바꾸지_않는다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 1);
		LocalDateTime dueDate = LocalDateTime.now().plusDays(1);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 35000))
				.thenReturn(virtualAccountPg(orderNo, PgStatus.WAITING_FOR_DEPOSIT, 35000, dueDate));
		confirm(buyer, orderNo, 35000).andExpect(status().isOk());

		mockMvc.perform(post("/api/v1/payments/webhook").contentType(MediaType.APPLICATION_JSON).content("""
				{"eventType":"DEPOSIT_CALLBACK","data":{"secret":"wrong-secret","status":"DONE","orderId":"%s"}}
				""".formatted(orderNo)))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("PAYMENT_WEBHOOK_UNAUTHORIZED"));
		assertThat(statusOf(orderNo)).isEqualTo("WAITING_DEPOSIT");
		verify(paymentGateway, never()).findByOrderNo(anyString());
	}

	@Test
	void 기한이_지난_가상계좌를_PG에서_미입금으로_확인하면_주문을_만료하고_재고를_돌려준다() throws Exception {
		long sku = insertProductWithSku("안전모", 30000, true, 5);
		String orderNo = createOrder(buyer, sku, 1);
		LocalDateTime dueDate = LocalDateTime.now().minusMinutes(1);
		PgPayment waiting = virtualAccountPg(orderNo, PgStatus.WAITING_FOR_DEPOSIT, 35000, dueDate);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 35000)).thenReturn(waiting);
		confirm(buyer, orderNo, 35000).andExpect(status().isOk());
		when(paymentGateway.findByOrderNo(orderNo)).thenReturn(Optional.of(waiting));

		scheduler.reconcileExpiredDeposits();

		assertThat(statusOf(orderNo)).isEqualTo("EXPIRED");
		assertThat(jdbcTemplate.queryForObject("select status from payment", String.class)).isEqualTo("FAILED");
		assertThat(jdbcTemplate.queryForObject(
				"select concat(virtual_account_number, '/', virtual_account_customer_name) from payment", String.class))
				.isEqualTo("****5678/홍**");
		assertThat(stockOf(sku)).isEqualTo(5);
	}

	@Test
	void 만료_작업이_돌기_전이라도_기한이_지난_주문은_결제할_수_없다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 1);
		jdbcTemplate.update("update orders set expires_at = ?", LocalDateTime.now().minusSeconds(1));
		entityManager.clear();

		confirm(buyer, orderNo, 35000).andExpect(status().isGone());
		verify(paymentGateway, never()).confirm(anyString(), anyString(), anyLong());
	}

	// ───────── 취소 ─────────

	@Test
	void 일반_회원은_관리자_주문_취소를_호출할_수_없다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("권한 검증 상품", 30000, true, 5), 1);
		mockMvc.perform(post("/api/v1/admin/orders/{orderId}/cancel", orderId(orderNo)).with(member(buyer))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"reason":"고객 요청"}
						"""))
				.andExpect(status().isForbidden());
		assertThat(statusOf(orderNo)).isEqualTo("PENDING");
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 관리자는_결제완료_주문을_환불하고_취소_이력을_남긴다() throws Exception {
		long skuId = insertProductWithSku("관리자 환불 상품", 30000, true, 5);
		String orderNo = payOrder(buyer, skuId, 2);
		long orderId = orderId(orderNo);
		long amount = jdbcTemplate.queryForObject("select total_amount from orders where id = ?", Long.class, orderId);
		when(paymentGateway.cancel(eq(PAYMENT_KEY), eq("관리자 재고 확인"), anyString()))
				.thenReturn(pg(orderNo, PgStatus.CANCELED, amount));

		mockMvc.perform(post("/api/v1/admin/orders/{orderId}/cancel", orderId).with(admin(buyer))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"reason":"관리자 재고 확인"}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("CANCELED"))
				.andExpect(jsonPath("$.data.cancelReason").value("관리자 재고 확인"))
				.andExpect(jsonPath("$.data.cancelledByMemberId").value(buyer))
				.andExpect(jsonPath("$.data.cancelledAt").isNotEmpty());

		assertThat(statusOf(orderNo)).isEqualTo("CANCELED");
		assertThat(stockOf(skuId)).isEqualTo(5);
		assertThat(jdbcTemplate.queryForObject("select status from payment where order_id = ?", String.class, orderId))
				.isEqualTo("CANCELED");
		verify(paymentGateway).cancel(eq(PAYMENT_KEY), eq("관리자 재고 확인"), anyString());
		cleanupAdminCancellation(orderId, skuId);
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 관리자는_결제대기_주문을_환불없이_만료하고_재고를_복구한다() throws Exception {
		long skuId = insertProductWithSku("관리자 주문 만료 상품", 30000, true, 5);
		String orderNo = createOrder(buyer, skuId, 2);
		long orderId = orderId(orderNo);

		mockMvc.perform(post("/api/v1/admin/orders/{orderId}/cancel", orderId).with(admin(buyer))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"reason":"고객 요청"}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("EXPIRED"))
				.andExpect(jsonPath("$.data.cancelReason").value("고객 요청"))
				.andExpect(jsonPath("$.data.items[0].status").value("CANCELED"));

		assertThat(stockOf(skuId)).isEqualTo(5);
		verify(paymentGateway, never()).cancel(anyString(), anyString(), anyString());
		cleanupAdminCancellation(orderId, skuId);
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 관리자는_가상계좌_입금대기_주문을_PG에서_취소한_뒤_만료한다() throws Exception {
		long skuId = insertProductWithSku("가상계좌 관리자 취소 상품", 30000, true, 5);
		String orderNo = createOrder(buyer, skuId, 1);
		long amount = jdbcTemplate.queryForObject("select total_amount from orders where order_no = ?", Long.class,
				orderNo);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, amount)).thenReturn(
				virtualAccountPg(orderNo, PgStatus.WAITING_FOR_DEPOSIT, amount, LocalDateTime.now().plusDays(1)));
		confirm(buyer, orderNo, amount).andExpect(status().isOk());
		long orderId = orderId(orderNo);
		when(paymentGateway.cancel(eq(PAYMENT_KEY), eq("가상계좌 취소"), anyString()))
				.thenReturn(pg(orderNo, PgStatus.CANCELED, amount));

		mockMvc.perform(post("/api/v1/admin/orders/{orderId}/cancel", orderId).with(admin(buyer))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"reason":"가상계좌 취소"}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("EXPIRED"))
				.andExpect(jsonPath("$.data.payment.status").value("FAILED"));

		assertThat(stockOf(skuId)).isEqualTo(5);
		verify(paymentGateway).cancel(eq(PAYMENT_KEY), eq("가상계좌 취소"), anyString());
		cleanupAdminCancellation(orderId, skuId);
	}

	@Test
	void 결제한_주문을_취소하면_PG에서_환불하고_재고를_되돌리며_두_번_취소되지_않는다() throws Exception {
		long sku = insertProductWithSku("안전모", 30000, true, 5);
		String orderNo = payOrder(buyer, sku, 2);
		assertThat(stockOf(sku)).isEqualTo(3);
		assertThat(salesCountOf(sku)).isEqualTo(2);
		when(paymentGateway.cancel(eq(PAYMENT_KEY), anyString(), anyString()))
				.thenReturn(pg(orderNo, PgStatus.CANCELED, 65000));

		mockMvc.perform(post("/api/v1/orders/{orderNo}/cancel", orderNo).with(member(buyer)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("CANCELED"))
				.andExpect(jsonPath("$.data.payment.status").value("CANCELED"))
				.andExpect(jsonPath("$.data.payment.balanceAmount").value(0))
				.andExpect(jsonPath("$.data.items[0].status").value("CANCELED"));
		assertThat(stockOf(sku)).isEqualTo(5);
		assertThat(salesCountOf(sku)).isZero();

		mockMvc.perform(post("/api/v1/orders/{orderNo}/cancel", orderNo).with(member(buyer)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CANCEL_NOT_ALLOWED"));
		assertThat(stockOf(sku)).isEqualTo(5);
		verify(paymentGateway, times(1)).cancel(anyString(), anyString(), anyString());
	}

	@Test
	void 가상계좌로_입금이_끝난_주문은_환불_계좌와_함께_취소한다() throws Exception {
		long sku = insertProductWithSku("가상계좌 환불 상품", 30000, true, 5);
		String orderNo = payWithDepositedVirtualAccount(buyer, sku, 1);
		RefundAccount account = new RefundAccount("20", "1002123456789", "홍길동");
		when(paymentGateway.cancel(eq(PAYMENT_KEY), anyString(), anyString(), eq(account)))
				.thenReturn(virtualAccountPg(orderNo, PgStatus.CANCELED, 35000, LocalDateTime.now().plusDays(1)));

		mockMvc.perform(get("/api/v1/orders/{orderNo}", orderNo).with(member(buyer)))
				.andExpect(jsonPath("$.data.refundAccountRequired").value(true));
		// 환불 계좌 없이는 취소하지 않는다.
		mockMvc.perform(post("/api/v1/orders/{orderNo}/cancel", orderNo).with(member(buyer)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("REFUND_ACCOUNT_REQUIRED"));
		assertThat(statusOf(orderNo)).isEqualTo("PAID");

		// 은행 점검 시간이라 계좌인증을 쓸 수 없어도 취소한다. 토스가 취소할 때 계좌를 다시 확인한다.
		when(bankAccountVerifier.enabled()).thenReturn(true);
		when(bankAccountVerifier.matches(account))
				.thenThrow(new BusinessException(ErrorCode.BANK_ACCOUNT_VERIFICATION_UNAVAILABLE));
		cancelWithRefundAccount(orderNo, "20", "1002-123-456789", " 홍길동 ")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("CANCELED"));
		verify(paymentGateway).cancel(eq(PAYMENT_KEY), anyString(), anyString(), eq(account));
		assertThat(refundAccountRows()).isZero();
	}

	@Test
	void 예금주가_다르거나_토스가_환불_계좌를_거절하면_취소하지_않고_계좌를_다시_받는다() throws Exception {
		long sku = insertProductWithSku("가상계좌 계좌확인 상품", 30000, true, 5);
		String orderNo = payWithDepositedVirtualAccount(buyer, sku, 1);

		// 계좌인증을 켰으면 토스에 환불을 요청하기 전에 예금주를 확인한다.
		when(bankAccountVerifier.enabled()).thenReturn(true);
		when(bankAccountVerifier.matches(any(RefundAccount.class))).thenReturn(false);
		cancelWithRefundAccount(orderNo, "20", "1002123456789", "김철수")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("REFUND_ACCOUNT_HOLDER_MISMATCH"));
		verify(paymentGateway, never()).cancel(anyString(), anyString(), anyString(), any(RefundAccount.class));
		assertThat(statusOf(orderNo)).isEqualTo("PAID");

		// 계좌인증을 꺼 두면 토스가 결제 취소에서 계좌를 확인한다. 거절하면 주문을 되돌리고 계좌를 다시 받는다.
		when(bankAccountVerifier.enabled()).thenReturn(false);
		when(paymentGateway.cancel(eq(PAYMENT_KEY), anyString(), anyString(), any(RefundAccount.class)))
				.thenThrow(new PgRejectedException("INVALID_REFUND_ACCOUNT_NUMBER", null));
		when(paymentGateway.findByOrderNo(orderNo))
				.thenReturn(Optional.of(virtualAccountPg(orderNo, PgStatus.DONE, 35000, LocalDateTime.now().plusDays(1))));
		cancelWithRefundAccount(orderNo, "20", "1002123456789", "홍길동")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("REFUND_ACCOUNT_INVALID"));
		assertThat(statusOf(orderNo)).isEqualTo("PAID");
		assertThat(refundAccountRows()).isZero();
	}

	@Test
	void 환불_계좌는_은행_목록의_은행_코드와_숫자_계좌번호로만_받는다() throws Exception {
		mockMvc.perform(get("/api/v1/refund-banks").with(anonymous()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(RefundBank.values().length))
				.andExpect(jsonPath("$.data[?(@.code == '88')].name").value(hasItem("신한은행")))
				.andExpect(jsonPath("$.data[?(@.code == '06')].name").value(hasItem("KB국민은행")));

		long sku = insertProductWithSku("가상계좌 입력 검사 상품", 30000, true, 5);
		String orderNo = payWithDepositedVirtualAccount(buyer, sku, 1);
		// 목록의 두 자리 코드만 받는다(금융결제원 세 자리 코드 004도 받지 않음). 결제사에 보내기 전에 막는다.
		cancelWithRefundAccount(orderNo, "004", "1002123456789", "홍길동")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.errors[0].field").value("refundAccount.bankCode"));
		cancelWithRefundAccount(orderNo, "20", "------", "홍길동")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[0].field").value("refundAccount.accountNumber"));
		verify(paymentGateway, never()).cancel(anyString(), anyString(), anyString(), any(RefundAccount.class));
		assertThat(statusOf(orderNo)).isEqualTo("PAID");
	}

	@Test
	void 환불_계좌_확인은_환불_계좌가_필요한_본인_주문에만_쓴다() throws Exception {
		long sku = insertProductWithSku("가상계좌 계좌인증 상품", 30000, true, 5);
		String orderNo = payWithDepositedVirtualAccount(buyer, sku, 1);
		String unpaidOrderNo = createOrder(buyer, sku, 1);

		// 계좌인증을 켜지 않았으면 화면이 확인 버튼을 숨기고 바로 취소를 보내게 알린다.
		verifyRefundAccount(buyer, orderNo)
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("BANK_ACCOUNT_VERIFICATION_NOT_CONFIGURED"));

		when(bankAccountVerifier.enabled()).thenReturn(true);
		when(bankAccountVerifier.matches(new RefundAccount("20", "1002123456789", "홍길동"))).thenReturn(true);
		verifyRefundAccount(buyer, orderNo)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.valid").value(true));
		// 남의 계좌 예금주를 알아보는 데 쓰지 못하게, 환불 계좌가 필요 없는 주문이나 남의 주문으로는 확인하지 않는다.
		verifyRefundAccount(buyer, unpaidOrderNo)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("REFUND_ACCOUNT_NOT_REQUIRED"));
		verifyRefundAccount(other, orderNo).andExpect(status().isNotFound());
		mockMvc.perform(post("/api/v1/orders/{orderNo}/refund-account/verify", orderNo)
						.contentType(MediaType.APPLICATION_JSON).content(REFUND_ACCOUNT))
				.andExpect(status().isUnauthorized());
		verify(bankAccountVerifier, times(1)).matches(any(RefundAccount.class));
	}

	@Test
	void 결과를_모르는_가상계좌_환불은_암호화해_둔_환불_계좌로_다시_요청하고_끝나면_지운다() throws Exception {
		long sku = insertProductWithSku("가상계좌 보정 상품", 30000, true, 5);
		String orderNo = payWithDepositedVirtualAccount(buyer, sku, 1);
		RefundAccount account = new RefundAccount("88", "110123456789", "홍길동");
		when(paymentGateway.cancel(eq(PAYMENT_KEY), anyString(), anyString(), eq(account)))
				.thenThrow(new PgUnavailableException("timeout", null))
				.thenReturn(virtualAccountPg(orderNo, PgStatus.CANCELED, 35000, LocalDateTime.now().plusDays(1)));
		when(paymentGateway.findByOrderNo(orderNo))
				.thenReturn(Optional.of(virtualAccountPg(orderNo, PgStatus.DONE, 35000, LocalDateTime.now().plusDays(1))));

		cancelWithRefundAccount(orderNo, "88", "110-123-456789", "홍길동").andExpect(status().isAccepted());
		assertThat(statusOf(orderNo)).isEqualTo("CANCEL_REQUESTED");
		// 계좌번호·예금주는 암호화해 둔다.
		entityManager.flush();
		String stored = jdbcTemplate.queryForObject("select account_number_cipher from order_refund_account",
				String.class);
		assertThat(stored).startsWith("v1:").doesNotContain("110123456789");

		jdbcTemplate.update("update orders set updated_at = ? where order_no = ?",
				LocalDateTime.now().minusMinutes(10), orderNo);
		entityManager.clear();
		scheduler.reconcileStuckCancellations();

		assertThat(statusOf(orderNo)).isEqualTo("CANCELED");
		verify(paymentGateway, times(2)).cancel(eq(PAYMENT_KEY), anyString(), anyString(), eq(account));
		assertThat(refundAccountRows()).isZero();
	}

	@Test
	void PG_환불_응답이_없으면_취소_중으로_유지하고_재고는_보정_전까지_그대로_둔다() throws Exception {
		long sku = insertProductWithSku("안전모", 30000, true, 5);
		String orderNo = payOrder(buyer, sku, 2);
		when(paymentGateway.cancel(anyString(), anyString(), anyString()))
				.thenThrow(new PgUnavailableException("timeout", null));
		when(paymentGateway.findByOrderNo(orderNo)).thenReturn(Optional.of(pg(orderNo, PgStatus.DONE, 65000)));

		mockMvc.perform(post("/api/v1/orders/{orderNo}/cancel", orderNo).with(member(buyer)))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.code").value("CANCEL_PENDING_CONFIRMATION"));

		assertThat(statusOf(orderNo)).isEqualTo("CANCEL_REQUESTED");
		assertThat(stockOf(sku)).isEqualTo(3);
		assertThat(salesCountOf(sku)).isEqualTo(2);
	}

	@Test
	void PG_취소_타임아웃_후_보정_작업이_같은_멱등키로_재시도하고_재고를_한번만_복구한다() throws Exception {
		long sku = insertProductWithSku("안전모", 30000, true, 5);
		String orderNo = payOrder(buyer, sku, 2);
		when(paymentGateway.cancel(anyString(), anyString(), anyString()))
				.thenThrow(new PgUnavailableException("timeout", null))
				.thenReturn(pg(orderNo, PgStatus.CANCELED, 65000));
		when(paymentGateway.findByOrderNo(orderNo)).thenReturn(Optional.of(pg(orderNo, PgStatus.DONE, 65000)));

		mockMvc.perform(post("/api/v1/orders/{orderNo}/cancel", orderNo).with(member(buyer)))
				.andExpect(status().isAccepted());
		assertThat(statusOf(orderNo)).isEqualTo("CANCEL_REQUESTED");
		assertThat(stockOf(sku)).isEqualTo(3);

		jdbcTemplate.update("update orders set updated_at = ? where order_no = ?",
				LocalDateTime.now().minusMinutes(10), orderNo);
		entityManager.clear();
		doReturn(Optional.of(pg(orderNo, PgStatus.DONE, 65000))).when(paymentGateway).findByOrderNo(orderNo);

		scheduler.reconcileStuckCancellations();
		scheduler.reconcileStuckCancellations();

		assertThat(statusOf(orderNo)).isEqualTo("CANCELED");
		assertThat(stockOf(sku)).isEqualTo(5);
		assertThat(salesCountOf(sku)).isZero();
		ArgumentCaptor<String> idempotencyKey = ArgumentCaptor.forClass(String.class);
		verify(paymentGateway, times(2)).cancel(eq(PAYMENT_KEY), anyString(), idempotencyKey.capture());
		assertThat(idempotencyKey.getAllValues()).hasSize(2).allMatch(key -> key.startsWith("cancel-"));
		assertThat(idempotencyKey.getAllValues().get(1)).isEqualTo(idempotencyKey.getAllValues().get(0));
	}

	@Test
	void 과거_CANCELED_Done_불일치도_PG를_조회하고_전액환불_확인_후_재고를_복구한다() throws Exception {
		long sku = insertProductWithSku("안전모", 30000, true, 5);
		String orderNo = payOrder(buyer, sku, 2);
		jdbcTemplate.update("update orders set status = 'CANCELED', updated_at = ? where order_no = ?",
				LocalDateTime.now().minusMinutes(10), orderNo);
		entityManager.clear();
		doReturn(Optional.of(pg(orderNo, PgStatus.CANCELED, 65000))).when(paymentGateway).findByOrderNo(orderNo);

		// 5분마다 도는 취소 보정은 취소 확인 중인 주문만 보고, 예전 불일치는 하루 한 번 도는 작업이 맡는다.
		scheduler.reconcileStuckCancellations();
		assertThat(jdbcTemplate.queryForObject("select status from payment", String.class)).isEqualTo("DONE");
		scheduler.reconcileLegacyCancellations();

		assertThat(statusOf(orderNo)).isEqualTo("CANCELED");
		assertThat(jdbcTemplate.queryForObject("select status from payment", String.class)).isEqualTo("CANCELED");
		assertThat(stockOf(sku)).isEqualTo(5);
		assertThat(salesCountOf(sku)).isZero();
	}

	@Test
	void 과거_CANCELED_Done_불일치에서_PG가_미취소면_기존_멱등키로_재요청한다() throws Exception {
		long sku = insertProductWithSku("안전모", 30000, true, 5);
		String orderNo = payOrder(buyer, sku, 2);
		jdbcTemplate.update("update orders set status = 'CANCELED', updated_at = ? where order_no = ?",
				LocalDateTime.now().minusMinutes(10), orderNo);
		entityManager.clear();
		doReturn(Optional.of(pg(orderNo, PgStatus.DONE, 65000))).when(paymentGateway).findByOrderNo(orderNo);
		when(paymentGateway.cancel(PAYMENT_KEY, "고객 주문 취소", "cancel-" + orderNo))
				.thenReturn(pg(orderNo, PgStatus.CANCELED, 65000));

		scheduler.reconcileLegacyCancellations();

		assertThat(statusOf(orderNo)).isEqualTo("CANCELED");
		assertThat(jdbcTemplate.queryForObject("select status from payment", String.class)).isEqualTo("CANCELED");
		assertThat(stockOf(sku)).isEqualTo(5);
		assertThat(salesCountOf(sku)).isZero();
		verify(paymentGateway).cancel(PAYMENT_KEY, "고객 주문 취소", "cancel-" + orderNo);
	}

	@Test
	void 멱등키_유효기간을_넘긴_미취소_주문은_자동으로_재요청하지_않는다() throws Exception {
		long sku = insertProductWithSku("안전모", 30000, true, 5);
		String orderNo = payOrder(buyer, sku, 2);
		jdbcTemplate.update("update orders set status = 'CANCELED', updated_at = ? where order_no = ?",
				LocalDateTime.now().minusDays(20), orderNo);
		entityManager.clear();
		doReturn(Optional.of(pg(orderNo, PgStatus.DONE, 65000))).when(paymentGateway).findByOrderNo(orderNo);

		scheduler.reconcileLegacyCancellations();

		assertThat(statusOf(orderNo)).isEqualTo("CANCELED");
		assertThat(jdbcTemplate.queryForObject("select status from payment", String.class)).isEqualTo("DONE");
		assertThat(stockOf(sku)).isEqualTo(3);
		verify(paymentGateway, never()).cancel(anyString(), anyString(), anyString());
	}

	@Test
	void 결제_전이거나_배송이_시작된_주문은_취소할_수_없다() throws Exception {
		long sku = insertProductWithSku("안전모", 30000, true, 9);
		String unpaid = createOrder(buyer, sku, 1);
		mockMvc.perform(post("/api/v1/orders/{orderNo}/cancel", unpaid).with(member(buyer)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CANCEL_NOT_ALLOWED"));

		String shipped = payOrder(other, sku, 1);
		jdbcTemplate.update("update orders set status = 'SHIPPED' where order_no = ?", shipped);
		entityManager.clear();
		mockMvc.perform(post("/api/v1/orders/{orderNo}/cancel", shipped).with(member(other)))
				.andExpect(status().isConflict());

		verify(paymentGateway, never()).cancel(anyString(), anyString(), anyString());
	}

	// ───────── FK 제약 ─────────

	@Test
	void 없는_회원이나_옵션이나_주문을_가리키는_행은_DB가_거부한다() throws Exception {
		String orderNo = createOrder(buyer, insertProductWithSku("안전모", 30000, true, 5), 1);
		Long orderId = jdbcTemplate.queryForObject("select id from orders where order_no = ?", Long.class, orderNo);

		// orders.member_id → member.id
		assertThatThrownBy(() -> jdbcTemplate.update("""
				insert into orders (order_no, member_id, status, total_amount, item_amount, discount_amount,
				                    shipping_fee, order_name, expires_at, version, created_at, updated_at)
				values ('NO-SUCH-MEMBER', 999999, 'PENDING', 1000, 1000, 0, 0, '주문', now(), 0, now(), now())
				""")).isInstanceOf(DataIntegrityViolationException.class);
		// order_item.sku_id → product_sku.id
		assertThatThrownBy(() -> jdbcTemplate.update("""
				insert into order_item (order_id, sku_id, product_name, option_name, order_price, quantity, status)
				values (?, 999999, '상품', '옵션', 1000, 1, 'ORDERED')
				""", orderId)).isInstanceOf(DataIntegrityViolationException.class);
		// payment.order_id → orders.id
		assertThatThrownBy(() -> jdbcTemplate.update("""
				insert into payment (order_id, payment_key, method, status, approved_amount, balance_amount,
				                     created_at, updated_at)
				values (999999, 'no-such-order', 'CARD', 'DONE', 1000, 1000, now(), now())
				""")).isInstanceOf(DataIntegrityViolationException.class);
	}

	// ───────── 동시성 ─────────

	/** 실제로 여러 스레드가 같은 옵션의 재고를 동시에 차감해도 재고보다 많이 팔리지 않는지 확인한다. */
	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 재고_5개에_20명이_동시에_주문해도_5명만_성공한다() throws Exception {
		long skuId = transactionTemplate.execute(status -> insertProductWithSku("동시성 테스트 상품", 1000, true, 5));
		try {
			int buyers = 20;
			ExecutorService pool = Executors.newFixedThreadPool(buyers);
			CountDownLatch start = new CountDownLatch(1);
			CountDownLatch done = new CountDownLatch(buyers);
			AtomicInteger succeeded = new AtomicInteger();

			for (int i = 0; i < buyers; i++) {
				pool.submit(() -> {
					try {
						start.await();
						int updated = transactionTemplate.execute(status -> productSkuRepository.decreaseStock(skuId, 1));
						succeeded.addAndGet(updated);
					} catch (InterruptedException e) {
						Thread.currentThread().interrupt();
					} finally {
						done.countDown();
					}
				});
			}
			start.countDown();
			assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
			pool.shutdown();

			assertThat(succeeded.get()).isEqualTo(5);
			assertThat(stockOf(skuId)).isZero();
		} finally {
			// 이 테스트는 트랜잭션 없이 돌아 자동으로 되돌려지지 않으므로 만든 데이터를 직접 지운다.
			jdbcTemplate.update("delete from product_sku where id = ?", skuId);
			jdbcTemplate.update("delete from product where name = '동시성 테스트 상품'");
			jdbcTemplate.update("delete from member where id in (?, ?)", buyer, other);
		}
	}

	// ───────── 도우미 ─────────

	private RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}

	private RequestPostProcessor admin(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}

	private long orderId(String orderNo) {
		return jdbcTemplate.queryForObject("select id from orders where order_no = ?", Long.class, orderNo);
	}

	private void cleanupAdminCancellation(long orderId, long skuId) {
		Long productId = jdbcTemplate.queryForObject("select product_id from product_sku where id = ?", Long.class, skuId);
		jdbcTemplate.update("delete from cart_item where member_id in (?, ?)", buyer, other);
		jdbcTemplate.update("delete from payment where order_id = ?", orderId);
		jdbcTemplate.update("delete from order_item where order_id = ?", orderId);
		jdbcTemplate.update("delete from orders where id = ?", orderId);
		jdbcTemplate.update("delete from product_sku where id = ?", skuId);
		jdbcTemplate.update("delete from product where id = ?", productId);
		jdbcTemplate.update("delete from member where id in (?, ?)", buyer, other);
	}

	private PgPayment pg(String orderNo, PgStatus status, long amount) {
		long balance = status == PgStatus.CANCELED ? 0 : amount;
		return new PgPayment(PAYMENT_KEY, orderNo, status, amount, balance, "CARD", LocalDateTime.now());
	}

	private PgPayment virtualAccountPg(String orderNo, PgStatus status, long amount, LocalDateTime dueDate) {
		long balance = status == PgStatus.CANCELED ? 0 : amount;
		return new PgPayment(PAYMENT_KEY, orderNo, status, amount, balance, "가상계좌", LocalDateTime.now(),
				new PgVirtualAccount("004", "12345678", "홍길동", dueDate), "webhook-secret");
	}

	private void addToCart(long memberId, long skuId, int quantity) throws Exception {
		mockMvc.perform(post("/api/v1/cart/items").with(member(memberId)).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"skuId":%d,"quantity":%d}
								""".formatted(skuId, quantity)))
				.andExpect(status().isOk());
	}

	private static final String DELIVERY = """
			{"recipient":"홍길동","recipientPhone":"010-1234-5678","zipCode":"06236",
			 "address":"서울시 강남구 테헤란로 1","addressDetail":"101호","deliveryRequest":"문 앞"}
			""";

	/** [{"skuId":..,"quantity":..}, ...] 옵션 ID와 수량을 번갈아 넣는다. */
	private String items(long... skuIdAndQuantity) {
		StringBuilder json = new StringBuilder("[");
		for (int i = 0; i < skuIdAndQuantity.length; i += 2) {
			if (i > 0) {
				json.append(',');
			}
			json.append("{\"skuId\":").append(skuIdAndQuantity[i]).append(",\"quantity\":")
					.append(skuIdAndQuantity[i + 1]).append('}');
		}
		return json.append(']').toString();
	}

	private ResultActions postOrder(long memberId, String idempotencyKey, String items) throws Exception {
		var request = post("/api/v1/orders").with(member(memberId)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"items\":" + items + ",\"delivery\":" + DELIVERY + "}");
		if (idempotencyKey != null) {
			request.header("Idempotency-Key", idempotencyKey);
		}
		return mockMvc.perform(request);
	}

	/** 장바구니에 담고, 담은 품목과 배송지로 주문을 만든 뒤 주문번호를 돌려준다. */
	private String createOrder(long memberId, long skuId, int quantity) throws Exception {
		addToCart(memberId, skuId, quantity);
		String body = postOrder(memberId, null, items(skuId, quantity))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.data.orderNo");
	}

	/** 주문을 만들고 결제 승인까지 마친다. */
	private String payOrder(long memberId, long skuId, int quantity) throws Exception {
		String orderNo = createOrder(memberId, skuId, quantity);
		long amount = jdbcTemplate.queryForObject("select total_amount from orders where order_no = ?", Long.class,
				orderNo);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, amount)).thenReturn(pg(orderNo, PgStatus.DONE, amount));
		confirm(memberId, orderNo, amount).andExpect(status().isOk());
		return orderNo;
	}

	private String payWithDepositedVirtualAccount(long memberId, long skuId, int quantity) throws Exception {
		String orderNo = createOrder(memberId, skuId, quantity);
		long amount = jdbcTemplate.queryForObject("select total_amount from orders where order_no = ?", Long.class,
				orderNo);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, amount))
				.thenReturn(virtualAccountPg(orderNo, PgStatus.DONE, amount, LocalDateTime.now().plusDays(1)));
		confirm(memberId, orderNo, amount).andExpect(status().isOk());
		return orderNo;
	}

	private ResultActions cancelWithRefundAccount(String orderNo, String bankCode, String accountNumber,
			String holderName) throws Exception {
		return mockMvc.perform(post("/api/v1/orders/{orderNo}/cancel", orderNo).with(member(buyer))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"refundAccount":{"bankCode":"%s","accountNumber":"%s","holderName":"%s"}}
						""".formatted(bankCode, accountNumber, holderName)));
	}

	/** 테스트 트랜잭션 안에서 저장·삭제한 환불 계좌를 DB에 반영한 뒤 센다. */
	private long refundAccountRows() {
		entityManager.flush();
		return jdbcTemplate.queryForObject("select count(*) from order_refund_account", Long.class);
	}

	private ResultActions verifyRefundAccount(long memberId, String orderNo) throws Exception {
		return mockMvc.perform(post("/api/v1/orders/{orderNo}/refund-account/verify", orderNo).with(member(memberId))
				.contentType(MediaType.APPLICATION_JSON).content(REFUND_ACCOUNT));
	}

	private static final String REFUND_ACCOUNT = """
			{"bankCode":"20","accountNumber":"1002-123-456789","holderName":"홍길동"}
			""";

	private org.springframework.test.web.servlet.ResultActions confirm(long memberId, String orderNo, long amount)
			throws Exception {
		return mockMvc.perform(post("/api/v1/payments/confirm").with(member(memberId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"paymentKey":"%s","orderId":"%s","amount":%d}
						""".formatted(PAYMENT_KEY, orderNo, amount)));
	}

	private long insertMember() {
		String email = UUID.randomUUID() + "@example.com";
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values (?, 'not-used', '구매자', 'USER', 'ACTIVE', now(), now())
				""", email);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private long insertProductWithSku(String name, long price, boolean priceVisible, int stock) {
		jdbcTemplate.update("""
				insert into product (name, base_price, price_visible, status, created_at, updated_at)
				values (?, ?, ?, 'ON_SALE', now(), now())
				""", name, price, priceVisible);
		Long productId = jdbcTemplate.queryForObject("select id from product where name = ?", Long.class, name);
		jdbcTemplate.update("""
				insert into product_sku (product_id, option_name, price, stock, version) values (?, '기본', ?, ?, 0)
				""", productId, price, stock);
		return jdbcTemplate.queryForObject("select id from product_sku where product_id = ?", Long.class, productId);
	}

	private int stockOf(long skuId) {
		return jdbcTemplate.queryForObject("select stock from product_sku where id = ?", Integer.class, skuId);
	}

	/** 옵션이 속한 상품의 누적 판매 수량 */
	private long salesCountOf(long skuId) {
		return jdbcTemplate.queryForObject("""
				select p.sales_count from product p join product_sku s on s.product_id = p.id where s.id = ?
				""", Long.class, skuId);
	}

	private String statusOf(String orderNo) {
		return jdbcTemplate.queryForObject("select status from orders where order_no = ?", String.class, orderNo);
	}
}
