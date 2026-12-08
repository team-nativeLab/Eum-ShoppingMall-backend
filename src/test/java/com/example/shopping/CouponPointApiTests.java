package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.payment.gateway.BankAccountVerifier;
import com.example.shopping.domain.payment.gateway.PaymentGateway;
import com.example.shopping.domain.payment.gateway.PgPayment;
import com.example.shopping.domain.payment.gateway.PgPayment.PgStatus;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

/**
 * 쿠폰·적립금(#256): 관리자 쿠폰·적립금 관리, 회원의 쿠폰 받기·등록, 주문에 쓰기와 주문이 끝났을 때 돌려주기.
 * 결제 취소까지 보려고 OrderPaymentTests와 같은 설정(가짜 PG)으로 띄운다(같은 스프링 컨텍스트를 다시 쓴다).
 */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:coupon-point-api-tests;MODE=MySQL",
		"app.alert.emails=ops@eum-shopping.test, dev@eum-shopping.test"})
@Import(RecordingEmailSender.Config.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CouponPointApiTests {

	private static final String PAYMENT_KEY = "pay-key-coupon";
	private static final long ADMIN_ID = 900L;

	private long buyer;
	private long other;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	@MockitoBean
	private PaymentGateway paymentGateway;

	@MockitoBean
	private BankAccountVerifier bankAccountVerifier;

	@BeforeEach
	void createMembers() {
		buyer = insertMember();
		other = insertMember();
	}

	@Test
	void 관리자가_쿠폰을_등록하면_상태는_기간과_중지로_계산하고_코드는_겹칠_수_없다() throws Exception {
		LocalDate today = LocalDate.now();
		mockMvc.perform(post("/api/v1/admin/coupons").with(admin()).contentType(MediaType.APPLICATION_JSON)
						.content(coupon("가입 축하", "welcome10", "RATE", 10, 5000L, 30000, "AUTOMATIC", 1000,
								today.minusDays(1), today.plusDays(30), false)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.code").value("WELCOME10"))
				.andExpect(jsonPath("$.data.status").value("ACTIVE"))
				.andExpect(jsonPath("$.data.issuedCount").value(0))
				.andExpect(jsonPath("$.data.usedCount").value(0))
				.andExpect(jsonPath("$.data.maxDiscountAmount").value(5000));

		// 코드는 대소문자를 가리지 않고 겹칠 수 없다.
		createCouponExpecting(coupon("다른 쿠폰", "Welcome10", "AMOUNT", 1000, null, 0, "DOWNLOAD", null,
				today, today.plusDays(1), false), 409, "COUPON_CODE_DUPLICATED");
		createCouponExpecting(coupon("기간 오류", "PERIOD1", "AMOUNT", 1000, null, 0, "DOWNLOAD", null,
				today, today.minusDays(1), false), 400, "COUPON_INVALID_PERIOD");
		createCouponExpecting(coupon("정률 오류", "RATE1", "RATE", 101, null, 0, "DOWNLOAD", null,
				today, today.plusDays(1), false), 400, "COUPON_INVALID_RATE");
		createCouponExpecting(coupon("유효기간 없음", "DAYS1", "AMOUNT", 1000, null, 0, "DOWNLOAD", null,
				today, today.plusDays(1), false).replace("\"PERIOD\"", "\"ISSUE_DAYS\""), 400,
				"COUPON_VALIDITY_DAYS_REQUIRED");

		long scheduled = createCoupon(coupon("예정", "LATER", "AMOUNT", 1000, null, 0, "DOWNLOAD", null,
				today.plusDays(1), today.plusDays(2), false));
		long ended = createCoupon(coupon("종료", "OVER", "AMOUNT", 1000, null, 0, "DOWNLOAD", null,
				today.minusDays(3), today.minusDays(1), false));
		mockMvc.perform(get("/api/v1/admin/coupons").with(admin()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(3))
				.andExpect(jsonPath("$.data.content[0].status").value("ENDED"))
				.andExpect(jsonPath("$.data.content[1].status").value("SCHEDULED"))
				.andExpect(jsonPath("$.data.content[2].status").value("ACTIVE"));

		// 중지는 수정 요청의 paused로 한다.
		mockMvc.perform(put("/api/v1/admin/coupons/{couponId}", scheduled).with(admin())
						.contentType(MediaType.APPLICATION_JSON).content(coupon("예정", "LATER", "AMOUNT", 2000, null,
								0, "DOWNLOAD", null, today.plusDays(1), today.plusDays(2), true)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PAUSED"))
				.andExpect(jsonPath("$.data.benefitValue").value(2000));

		// 발급하지 않은 쿠폰은 지울 수 있다.
		mockMvc.perform(delete("/api/v1/admin/coupons/{couponId}", ended).with(admin()))
				.andExpect(status().isOk());
		mockMvc.perform(delete("/api/v1/admin/coupons/{couponId}", ended).with(admin()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("COUPON_NOT_FOUND"));
	}

	@Test
	void 자동_쿠폰은_한_번만_발급되고_받기_쿠폰은_발급_수까지만_받으며_코드는_대소문자를_가리지_않는다() throws Exception {
		LocalDate today = LocalDate.now();
		long automatic = createCoupon(coupon("자동", "AUTO1", "AMOUNT", 3000, null, 0, "AUTOMATIC", null,
				today, today.plusDays(10), false));
		long download = createCoupon(coupon("받기", "DOWN1", "AMOUNT", 2000, null, 0, "DOWNLOAD", 1,
				today, today.plusDays(10), false));
		long code = createCoupon(coupon("코드", "SUMMER5", "RATE", 5, 10000L, 0, "CODE", null,
				today, today.plusDays(10), false));

		mockMvc.perform(get("/api/v1/me/coupons").with(member(buyer)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data", hasSize(1)))
				.andExpect(jsonPath("$.data[0].couponId").value(automatic))
				.andExpect(jsonPath("$.data[0].status").value("AVAILABLE"))
				.andExpect(jsonPath("$.data[0].expiresAt").value(today.plusDays(10) + "T23:59:59"));
		mockMvc.perform(get("/api/v1/me/coupons").with(member(buyer)))
				.andExpect(jsonPath("$.data", hasSize(1)));

		mockMvc.perform(get("/api/v1/me/coupons/offers").with(member(buyer)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data", hasSize(3)))
				.andExpect(jsonPath("$.data[0].id").value(code))
				.andExpect(jsonPath("$.data[0].issueMethod").value("CODE"))
				.andExpect(jsonPath("$.data[0].acquired").value(false))
				.andExpect(jsonPath("$.data[0].code").doesNotExist())
				.andExpect(jsonPath("$.data[2].id").value(automatic))
				.andExpect(jsonPath("$.data[2].acquired").value(true));

		download(buyer, download).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.couponId").value(download))
				.andExpect(jsonPath("$.data.discountValue").value(2000));
		download(buyer, download).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_ALREADY_ISSUED"));
		// 발급 수(1장)가 다 찼다.
		download(other, download).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_NOT_ISSUABLE"));
		mockMvc.perform(get("/api/v1/me/coupons/offers").with(member(other)))
				.andExpect(jsonPath("$.data[?(@.id == " + download + ")]").isEmpty());
		// 코드 쿠폰은 받기로 받을 수 없다.
		download(buyer, code).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("COUPON_NOT_FOUND"));

		redeem(buyer, " summer5 ").andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.couponId").value(code))
				.andExpect(jsonPath("$.data.discountType").value("RATE"));
		redeem(buyer, "SUMMER5").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_ALREADY_ISSUED"));
		redeem(buyer, "NOPE").andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("COUPON_CODE_NOT_FOUND"));
		// 받기 쿠폰의 코드로는 등록하지 못한다.
		redeem(other, "DOWN1").andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("COUPON_CODE_NOT_FOUND"));

		mockMvc.perform(get("/api/v1/admin/coupons").with(admin()))
				.andExpect(jsonPath("$.data.content[1].issuedCount").value(1));
		mockMvc.perform(delete("/api/v1/admin/coupons/{couponId}", download).with(admin()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_IN_USE"));

		// 관리자가 중지하면 받은 쿠폰도 쓸 수 없다.
		mockMvc.perform(put("/api/v1/admin/coupons/{couponId}", automatic).with(admin())
						.contentType(MediaType.APPLICATION_JSON).content(coupon("자동", "AUTO1", "AMOUNT", 3000, null,
								0, "AUTOMATIC", null, today, today.plusDays(10), true)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/me/coupons").param("status", "PAUSED").with(member(buyer)))
				.andExpect(jsonPath("$.data", hasSize(1)))
				.andExpect(jsonPath("$.data[0].couponId").value(automatic));
		mockMvc.perform(get("/api/v1/me/coupons").param("status", "AVAILABLE").with(member(buyer)))
				.andExpect(jsonPath("$.data", hasSize(2)));
	}

	@Test
	void 관리자가_적립금을_지급_차감하면_회원은_잔액과_내역을_보고_사유는_관리자만_본다() throws Exception {
		adjustPoints(buyer, 5000, "이벤트 당첨", null).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.description").value("관리자 지급"))
				.andExpect(jsonPath("$.data.reason").value("이벤트 당첨"))
				.andExpect(jsonPath("$.data.adminId").value(ADMIN_ID));
		adjustPoints(buyer, -7000, "회수", null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("POINTS_INSUFFICIENT"));
		adjustPoints(buyer, 0, "실수", null).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("POINTS_ZERO_AMOUNT"));
		adjustPoints(buyer, -2000, "중복 지급 회수", "오지급 회수").andExpect(status().isCreated());
		adjustPoints(Long.MAX_VALUE, 1000, "없는 회원", null).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));

		mockMvc.perform(get("/api/v1/me/points").with(member(buyer)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.balance").value(3000))
				.andExpect(jsonPath("$.data.history.totalElements").value(2))
				.andExpect(jsonPath("$.data.history.content[0].amount").value(-2000))
				.andExpect(jsonPath("$.data.history.content[0].description").value("오지급 회수"))
				.andExpect(jsonPath("$.data.history.content[0].reason").doesNotExist())
				.andExpect(jsonPath("$.data.history.content[1].amount").value(5000));
		mockMvc.perform(get("/api/v1/me").with(member(buyer)))
				.andExpect(jsonPath("$.data.pointBalance").value(3000));
		mockMvc.perform(get("/api/v1/admin/points").param("memberId", String.valueOf(buyer)).with(admin()))
				.andExpect(jsonPath("$.data.totalElements").value(2))
				.andExpect(jsonPath("$.data.content[0].reason").value("중복 지급 회수"))
				.andExpect(jsonPath("$.data.content[0].memberId").value(buyer));
		mockMvc.perform(get("/api/v1/admin/users/{userId}", buyer).with(admin()))
				.andExpect(jsonPath("$.data.pointBalance").value(3000));
		mockMvc.perform(get("/api/v1/me/points").with(member(other)))
				.andExpect(jsonPath("$.data.balance").value(0))
				.andExpect(jsonPath("$.data.history.totalElements").value(0));
	}

	@Test
	void 쿠폰과_적립금으로_주문하면_할인하고_배송비는_할인_전_금액으로_정하며_새_주문이_이전_주문을_만료시키면_돌려준다()
			throws Exception {
		setShippingPolicy(3000, 50000L);
		long sku = insertProductWithSku("안전화", 25000, 10);
		long memberCoupon = downloadNewCoupon(buyer, "AMOUNT", 5000, null, 30000);
		adjustPoints(buyer, 10000, "보상", null).andExpect(status().isCreated());

		// 할인 후 45,000원이지만 무료배송은 할인 전 50,000원으로 정한다.
		preview(buyer, sku, 2, memberCoupon, 4000)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.itemAmount").value(50000))
				.andExpect(jsonPath("$.data.discountAmount").value(5000))
				.andExpect(jsonPath("$.data.shippingFee").value(0))
				.andExpect(jsonPath("$.data.pointsUsed").value(4000))
				.andExpect(jsonPath("$.data.totalAmount").value(41000))
				.andExpect(jsonPath("$.data.pointBalance").value(10000))
				.andExpect(jsonPath("$.data.maxUsablePoints").value(10000));
		assertThat(stockOf(sku)).isEqualTo(10);

		String orderNo = JsonPath.read(order(buyer, sku, 2, memberCoupon, 4000)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.amount").value(41000))
				.andReturn().getResponse().getContentAsString(), "$.data.orderNo");
		mockMvc.perform(get("/api/v1/orders/{orderNo}", orderNo).with(member(buyer)))
				.andExpect(jsonPath("$.data.itemAmount").value(50000))
				.andExpect(jsonPath("$.data.discountAmount").value(5000))
				.andExpect(jsonPath("$.data.pointsUsed").value(4000))
				.andExpect(jsonPath("$.data.shippingFee").value(0))
				.andExpect(jsonPath("$.data.totalAmount").value(41000));
		myCouponStatusIs(buyer, memberCoupon, "USED");
		mockMvc.perform(get("/api/v1/me/points").with(member(buyer)))
				.andExpect(jsonPath("$.data.balance").value(6000))
				.andExpect(jsonPath("$.data.history.content[0].amount").value(-4000))
				.andExpect(jsonPath("$.data.history.content[0].description").value("주문 적립금 사용"));
		mockMvc.perform(get("/api/v1/admin/coupons").with(admin()))
				.andExpect(jsonPath("$.data.content[0].usedCount").value(1));

		// 결제하지 않고 새 주문을 만들면 이전 주문이 만료되고, 쓴 쿠폰·적립금이 돌아온다.
		order(buyer, sku, 1, null, 0).andExpect(status().isCreated());
		assertThat(statusOf(orderNo)).isEqualTo("EXPIRED");
		myCouponStatusIs(buyer, memberCoupon, "AVAILABLE");
		mockMvc.perform(get("/api/v1/me/points").with(member(buyer)))
				.andExpect(jsonPath("$.data.balance").value(10000))
				.andExpect(jsonPath("$.data.history.content[0].amount").value(4000))
				.andExpect(jsonPath("$.data.history.content[0].description").value("주문 취소·만료로 적립금 복원"));
		mockMvc.perform(get("/api/v1/admin/coupons").with(admin()))
				.andExpect(jsonPath("$.data.content[0].usedCount").value(0));
		assertThat(stockOf(sku)).isEqualTo(9);
	}

	@Test
	void 쓸_수_없는_쿠폰이나_모자란_적립금이면_주문을_만들지_않고_재고도_잡지_않는다() throws Exception {
		setShippingPolicy(0, null);
		long sku = insertProductWithSku("장갑", 1000, 10);
		long bigCoupon = downloadNewCoupon(buyer, "AMOUNT", 500, null, 5000);
		adjustPoints(buyer, 950, "보상", null).andExpect(status().isCreated());
		long othersCoupon = downloadNewCoupon(other, "AMOUNT", 100, null, 0);

		order(buyer, sku, 1, bigCoupon, 0).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_MINIMUM_ORDER_NOT_MET"));
		order(buyer, sku, 1, othersCoupon, 0).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("COUPON_NOT_FOUND"));
		order(buyer, sku, 2, null, 951).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("POINTS_INSUFFICIENT"));
		adjustPoints(buyer, 2000, "보상", null).andExpect(status().isCreated());
		order(buyer, sku, 1, null, 1001).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("POINTS_EXCEED_ORDER"));
		// 배송비가 없어 1,000원 - 적립금 950원 = 50원. 결제창 최소 금액(100원)보다 적다.
		order(buyer, sku, 1, null, 950).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("ORDER_PAYMENT_AMOUNT_TOO_SMALL"));
		preview(buyer, sku, 1, null, 0)
				.andExpect(jsonPath("$.data.maxUsablePoints").value(900));
		assertThat(stockOf(sku)).isEqualTo(10);
		assertThat(jdbcTemplate.queryForObject("select count(*) from orders where member_id = ?", Long.class, buyer))
				.isZero();

		order(buyer, sku, 1, null, 900).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.amount").value(100));
	}

	@Test
	void 결제한_주문에_쓴_쿠폰은_다른_주문에_못_쓰고_주문을_취소하면_쿠폰과_적립금을_돌려준다() throws Exception {
		setShippingPolicy(3000, null);
		long sku = insertProductWithSku("안전모", 30000, 10);
		long memberCoupon = downloadNewCoupon(buyer, "RATE", 10, 2000L, 0);
		adjustPoints(buyer, 5000, "보상", null).andExpect(status().isCreated());

		// 30,000원의 10%는 3,000원이지만 최대 할인 2,000원
		String orderNo = JsonPath.read(order(buyer, sku, 1, memberCoupon, 1000)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.amount").value(30000))
				.andReturn().getResponse().getContentAsString(), "$.data.orderNo");
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, 30000)).thenReturn(pg(orderNo, PgStatus.DONE, 30000));
		mockMvc.perform(post("/api/v1/payments/confirm").with(member(buyer)).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"paymentKey":"%s","orderId":"%s","amount":30000}
								""".formatted(PAYMENT_KEY, orderNo)))
				.andExpect(status().isOk());

		// 결제한 주문은 새 주문이 만료시키지 않으므로 같은 쿠폰을 또 쓸 수 없다.
		order(buyer, sku, 1, memberCoupon, 0).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_NOT_APPLICABLE"));

		when(paymentGateway.cancel(eq(PAYMENT_KEY), anyString(), anyString()))
				.thenReturn(pg(orderNo, PgStatus.CANCELED, 30000));
		mockMvc.perform(post("/api/v1/orders/{orderNo}/cancel", orderNo).with(member(buyer)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("CANCELED"));
		myCouponStatusIs(buyer, memberCoupon, "AVAILABLE");
		mockMvc.perform(get("/api/v1/me/points").with(member(buyer)))
				.andExpect(jsonPath("$.data.balance").value(5000));
		mockMvc.perform(get("/api/v1/admin/orders/{orderId}", orderId(orderNo)).with(admin()))
				.andExpect(jsonPath("$.data.discountAmount").value(2000))
				.andExpect(jsonPath("$.data.pointsUsed").value(1000))
				.andExpect(jsonPath("$.data.memberCouponId").value(memberCoupon));
	}

	// ───────── 도우미 ─────────

	private String coupon(String name, String code, String benefitType, long benefitValue, Long maxDiscount,
			long minimumOrder, String issueMethod, Integer issueLimit, LocalDate startsAt, LocalDate endsAt,
			boolean paused) {
		return """
				{"name":"%s","code":"%s","benefitType":"%s","benefitValue":%d,"maxDiscountAmount":%s,
				 "minimumOrderAmount":%d,"issueMethod":"%s","issueLimit":%s,"validityMode":"PERIOD",
				 "startsAt":"%s","endsAt":"%s","paused":%s,"notice":"안내"}
				""".formatted(name, code, benefitType, benefitValue, maxDiscount, minimumOrder, issueMethod,
				issueLimit, startsAt, endsAt, paused);
	}

	private long createCoupon(String json) throws Exception {
		String body = mockMvc.perform(post("/api/v1/admin/coupons").with(admin())
						.contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.data.id")).longValue();
	}

	private void createCouponExpecting(String json, int status, String code) throws Exception {
		mockMvc.perform(post("/api/v1/admin/coupons").with(admin()).contentType(MediaType.APPLICATION_JSON)
						.content(json))
				.andExpect(status().is(status))
				.andExpect(jsonPath("$.code").value(code));
	}

	/** 받기 쿠폰을 새로 만들어 회원이 받게 하고 받은 쿠폰 ID를 돌려준다. */
	private long downloadNewCoupon(long memberId, String benefitType, long value, Long maxDiscount,
			long minimumOrder) throws Exception {
		LocalDate today = LocalDate.now();
		long couponId = createCoupon(coupon("주문 쿠폰", "C" + UUID.randomUUID().toString().substring(0, 8),
				benefitType, value, maxDiscount, minimumOrder, "DOWNLOAD", null, today, today.plusDays(5), false));
		String body = download(memberId, couponId).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.data.id")).longValue();
	}

	private ResultActions download(long memberId, long couponId) throws Exception {
		return mockMvc.perform(post("/api/v1/me/coupons/{couponId}/download", couponId).with(member(memberId)));
	}

	private ResultActions redeem(long memberId, String code) throws Exception {
		return mockMvc.perform(post("/api/v1/me/coupons/redeem").with(member(memberId))
				.contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + code + "\"}"));
	}

	private void myCouponStatusIs(long memberId, long memberCouponId, String status) throws Exception {
		mockMvc.perform(get("/api/v1/me/coupons").with(member(memberId)))
				.andExpect(jsonPath("$.data[?(@.id == " + memberCouponId + ")].status").value(status));
	}

	private ResultActions adjustPoints(long memberId, long amount, String reason, String description)
			throws Exception {
		return mockMvc.perform(post("/api/v1/admin/points").with(admin())
				.header("Idempotency-Key", java.util.UUID.randomUUID())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"memberId":%d,"amount":%d,"reason":"%s","description":%s}
						""".formatted(memberId, amount, reason, description == null ? "null" : "\"" + description + "\"")));
	}

	private void setShippingPolicy(long shippingFee, Long freeShippingThreshold) throws Exception {
		mockMvc.perform(put("/api/v1/admin/shipping-policy").with(admin()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"shippingFee\":%d,\"freeShippingThreshold\":%s}"
								.formatted(shippingFee, freeShippingThreshold)))
				.andExpect(status().isOk());
	}

	private ResultActions preview(long memberId, long skuId, int quantity, Long memberCouponId, long points)
			throws Exception {
		return mockMvc.perform(post("/api/v1/orders/preview").with(member(memberId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"items":[{"skuId":%d,"quantity":%d}],"zipCode":"06236","memberCouponId":%s,"pointsToUse":%d}
						""".formatted(skuId, quantity, memberCouponId, points)));
	}

	private ResultActions order(long memberId, long skuId, int quantity, Long memberCouponId, long points)
			throws Exception {
		return mockMvc.perform(post("/api/v1/orders").with(member(memberId)).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"items":[{"skuId":%d,"quantity":%d}],
						 "delivery":{"recipient":"홍길동","recipientPhone":"010-1234-5678","zipCode":"06236",
						             "address":"서울시 강남구 테헤란로 1","addressDetail":"101호","deliveryRequest":"문 앞"},
						 "memberCouponId":%s,"pointsToUse":%d}
						""".formatted(skuId, quantity, memberCouponId, points)));
	}

	private PgPayment pg(String orderNo, PgStatus status, long amount) {
		long balance = status == PgStatus.CANCELED ? 0 : amount;
		return new PgPayment(PAYMENT_KEY, orderNo, status, amount, balance, "CARD", LocalDateTime.now());
	}

	private RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}

	private RequestPostProcessor admin() {
		return jwt().jwt(token -> token.subject(String.valueOf(ADMIN_ID)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}

	private long insertMember() {
		String email = UUID.randomUUID() + "@example.com";
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values (?, 'not-used', '구매자', 'USER', 'ACTIVE', now(), now())
				""", email);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private long insertProductWithSku(String name, long price, int stock) {
		jdbcTemplate.update("""
				insert into product (name, base_price, price_visible, status, created_at, updated_at)
				values (?, ?, true, 'ON_SALE', now(), now())
				""", name, price);
		Long productId = jdbcTemplate.queryForObject("select max(id) from product where name = ?", Long.class, name);
		jdbcTemplate.update("""
				insert into product_sku (product_id, option_name, price, stock, version) values (?, '기본', ?, ?, 0)
				""", productId, price, stock);
		return jdbcTemplate.queryForObject("select id from product_sku where product_id = ?", Long.class, productId);
	}

	private int stockOf(long skuId) {
		entityManager.flush();
		return jdbcTemplate.queryForObject("select stock from product_sku where id = ?", Integer.class, skuId);
	}

	private String statusOf(String orderNo) {
		entityManager.flush();
		return jdbcTemplate.queryForObject("select status from orders where order_no = ?", String.class, orderNo);
	}

	private long orderId(String orderNo) {
		return jdbcTemplate.queryForObject("select id from orders where order_no = ?", Long.class, orderNo);
	}
}
