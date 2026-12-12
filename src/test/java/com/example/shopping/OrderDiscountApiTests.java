package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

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

/**
 * 주문 할인(#283): 사업자 회원 할인, 상품 쿠폰·주문 쿠폰, 첫 구매 할인과 쿠폰 설정. 주문 상품마다 나눈 할인·적립금을 저장한다.
 * 결제 취소까지 보려고 CouponPointApiTests와 같은 설정(가짜 PG)으로 띄운다(같은 스프링 컨텍스트를 다시 쓴다).
 */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:coupon-point-api-tests;MODE=MySQL",
		"app.alert.emails=ops@eum-shopping.test, dev@eum-shopping.test"})
@Import(RecordingEmailSender.Config.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class OrderDiscountApiTests {

	private static final String PAYMENT_KEY = "pay-key-discount";
	private static final long ADMIN_ID = 900L;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoBean
	private PaymentGateway paymentGateway;

	@MockitoBean
	private BankAccountVerifier bankAccountVerifier;

	@Test
	void 사업자_회원은_정한_카테고리와_하위_카테고리_상품만_할인받고_쿠폰과_함께_할인하지_않으면_쿠폰을_쓸_때_빠진다()
			throws Exception {
		setShippingPolicy(3000, null);
		long gear = createCategory(null);
		long helmets = createCategory(gear);
		long helmet = insertProductWithSku("안전모", 20000, helmets);
		long tape = insertProductWithSku("테이프", 10000, null);
		long business = insertMember("APPROVED");
		long personal = insertMember(null);
		updateDiscount(business(true, 10, "CATEGORIES", "[" + gear + "]", false), firstPurchase(false, 0, 0));

		// 안전모(고른 카테고리의 하위 카테고리) 20,000원의 10%만 깎는다.
		preview(business, items(line(helmet, null), line(tape, null)), null, 0)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.itemAmount").value(30000))
				.andExpect(jsonPath("$.data.businessDiscountAmount").value(2000))
				.andExpect(jsonPath("$.data.couponDiscountAmount").value(0))
				.andExpect(jsonPath("$.data.discountAmount").value(2000))
				.andExpect(jsonPath("$.data.totalAmount").value(31000))
				.andExpect(jsonPath("$.data.items[0].skuId").value(helmet))
				.andExpect(jsonPath("$.data.items[0].amount").value(20000))
				.andExpect(jsonPath("$.data.items[0].discountAmount").value(2000))
				.andExpect(jsonPath("$.data.items[1].discountAmount").value(0));
		preview(personal, items(line(helmet, null)), null, 0)
				.andExpect(jsonPath("$.data.businessDiscountAmount").value(0))
				.andExpect(jsonPath("$.data.totalAmount").value(23000));

		long orderCoupon = downloadNewCoupon(business, "AMOUNT", 1000, "");
		preview(business, items(line(helmet, null), line(tape, null)), orderCoupon, 0)
				.andExpect(jsonPath("$.data.businessDiscountAmount").value(0))
				.andExpect(jsonPath("$.data.couponDiscountAmount").value(1000))
				.andExpect(jsonPath("$.data.totalAmount").value(32000));
		// 함께 할인하면 사업자 회원 할인 뒤 남은 금액에 쿠폰을 쓴다.
		updateDiscount(business(true, 10, "CATEGORIES", "[" + gear + "]", true), firstPurchase(false, 0, 0));
		preview(business, items(line(helmet, null), line(tape, null)), orderCoupon, 0)
				.andExpect(jsonPath("$.data.businessDiscountAmount").value(2000))
				.andExpect(jsonPath("$.data.couponDiscountAmount").value(1000))
				.andExpect(jsonPath("$.data.discountAmount").value(3000));

		String orderNo = createOrder(business, items(line(helmet, null), line(tape, null)), null, 0, 31000);
		mockMvc.perform(get("/api/v1/orders/{orderNo}", orderNo).with(member(business)))
				.andExpect(jsonPath("$.data.discountAmount").value(2000))
				.andExpect(jsonPath("$.data.businessDiscountAmount").value(2000))
				.andExpect(jsonPath("$.data.couponDiscountAmount").value(0))
				.andExpect(jsonPath("$.data.items[0].discountAmount").value(2000))
				.andExpect(jsonPath("$.data.items[1].discountAmount").value(0));
	}

	@Test
	void 상품_쿠폰은_대상_옵션_하나에_쓰고_주문_쿠폰은_남은_금액에_쓰며_함께_쓸지는_쿠폰_설정을_따른다() throws Exception {
		setShippingPolicy(3000, null);
		long buyer = insertMember(null);
		long helmet = insertProductWithSku("안전모", 20000, null);
		long tape = insertProductWithSku("테이프", 10000, null);
		long productCoupon = downloadNewCoupon(buyer, "AMOUNT", 3000,
				",\"couponType\":\"PRODUCT\",\"targetType\":\"PRODUCTS\",\"productIds\":[" + productOf(helmet) + "]");
		long orderCoupon = downloadNewCoupon(buyer, "RATE", 10, "");
		long otherCategoryCoupon = downloadNewCoupon(buyer, "AMOUNT", 500,
				",\"couponType\":\"PRODUCT\",\"targetType\":\"CATEGORIES\",\"categoryIds\":[" + createCategory(null)
						+ "]");

		// 주문서에서 고를 수 있는 쿠폰과 그 쿠폰 한 장만 쓸 때의 할인
		String body = preview(buyer, items(line(helmet, null), line(tape, null)), null, 0)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.availableCoupons.length()").value(3))
				.andReturn().getResponse().getContentAsString();
		Map<String, Object> product = option(body, productCoupon);
		assertThat(product.get("couponType")).isEqualTo("PRODUCT");
		assertThat(product.get("applicable")).isEqualTo(true);
		assertThat(longs(product.get("applicableSkuIds"))).containsExactly(helmet);
		assertThat(((Number) product.get("expectedDiscountAmount")).longValue()).isEqualTo(3000);
		Map<String, Object> order = option(body, orderCoupon);
		assertThat(order.get("couponType")).isEqualTo("ORDER");
		assertThat(longs(order.get("applicableSkuIds"))).containsExactly(helmet, tape);
		assertThat(((Number) order.get("expectedDiscountAmount")).longValue()).isEqualTo(3000);
		Map<String, Object> other = option(body, otherCategoryCoupon);
		assertThat(other.get("applicable")).isEqualTo(false);
		assertThat(other.get("unavailableReason")).isEqualTo("COUPON_TARGET_MISMATCH");

		// 상품 쿠폰 3,000원을 안전모에 쓰고, 주문 쿠폰 10%는 남은 27,000원에 써 2,700원을 남은 금액 비율로 나눈다.
		preview(buyer, items(line(helmet, productCoupon), line(tape, null)), orderCoupon, 0)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.couponDiscountAmount").value(5700))
				.andExpect(jsonPath("$.data.discountAmount").value(5700))
				.andExpect(jsonPath("$.data.items[0].memberCouponId").value(productCoupon))
				.andExpect(jsonPath("$.data.items[0].discountAmount").value(4700))
				.andExpect(jsonPath("$.data.items[1].memberCouponId").doesNotExist())
				.andExpect(jsonPath("$.data.items[1].discountAmount").value(1000))
				.andExpect(jsonPath("$.data.totalAmount").value(27300));

		preview(buyer, items(line(helmet, null), line(tape, productCoupon)), null, 0)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_TARGET_MISMATCH"));
		preview(buyer, items(line(helmet, orderCoupon)), null, 0)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COUPON_TYPE_MISMATCH"));
		preview(buyer, items(line(helmet, null)), productCoupon, 0)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COUPON_TYPE_MISMATCH"));
		preview(buyer, items(line(helmet, productCoupon), line(tape, productCoupon)), null, 0)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		// 쿠폰 설정: 상품 쿠폰과 주문 쿠폰, 쿠폰과 적립금을 함께 쓰지 못하게 할 수 있다.
		adjustPoints(buyer, 5000);
		updateCouponPolicy(false, false, true, true);
		preview(buyer, items(line(helmet, productCoupon), line(tape, null)), orderCoupon, 0)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_NOT_COMBINABLE"));
		preview(buyer, items(line(helmet, null)), orderCoupon, 1000)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_WITH_POINTS_NOT_ALLOWED"));
		preview(buyer, items(line(helmet, null)), orderCoupon, 0)
				.andExpect(jsonPath("$.data.maxUsablePoints").value(0))
				.andExpect(jsonPath("$.data.couponWithPointsAllowed").value(false))
				.andExpect(jsonPath("$.data.productAndOrderCouponAllowed").value(false));
		updateCouponPolicy(true, true, true, true);

		// 적립금은 할인 뒤 남은 금액 비율로 나눈다(15,300 : 9,000).
		String orderNo = createOrder(buyer, items(line(helmet, productCoupon), line(tape, null)), orderCoupon, 1000,
				26300);
		mockMvc.perform(get("/api/v1/orders/{orderNo}", orderNo).with(member(buyer)))
				.andExpect(jsonPath("$.data.couponDiscountAmount").value(5700))
				.andExpect(jsonPath("$.data.pointsUsed").value(1000))
				.andExpect(jsonPath("$.data.items[0].memberCouponId").value(productCoupon))
				.andExpect(jsonPath("$.data.items[0].discountAmount").value(4700))
				.andExpect(jsonPath("$.data.items[0].pointsAmount").value(629))
				.andExpect(jsonPath("$.data.items[1].discountAmount").value(1000))
				.andExpect(jsonPath("$.data.items[1].pointsAmount").value(371));
		mockMvc.perform(get("/api/v1/admin/orders/{orderId}", orderId(orderNo)).with(admin()))
				.andExpect(jsonPath("$.data.memberCouponId").value(orderCoupon))
				.andExpect(jsonPath("$.data.items[0].memberCouponId").value(productCoupon));
		myCouponStatusIs(buyer, productCoupon, "USED");
		myCouponStatusIs(buyer, orderCoupon, "USED");

		// 결제하지 않고 새 주문을 만들면 이전 주문이 만료되고 두 쿠폰이 모두 돌아온다.
		createOrder(buyer, items(line(tape, null)), null, 0, 13000);
		myCouponStatusIs(buyer, productCoupon, "AVAILABLE");
		myCouponStatusIs(buyer, orderCoupon, "AVAILABLE");
	}

	@Test
	void 첫_구매_할인은_결제한_주문이_없는_회원만_받고_결제_금액을_100원_아래로_깎지_않는다() throws Exception {
		setShippingPolicy(0, null);
		long shoes = insertProductWithSku("안전화", 20000, null);
		long plugs = insertProductWithSku("귀마개", 5050, null);
		long buyer = insertMember(null);
		updateDiscount(business(false, 0, "ALL", "[]", true), firstPurchase(true, 5000, 10000));

		preview(buyer, items(line(shoes, null)), null, 0)
				.andExpect(jsonPath("$.data.firstPurchaseDiscountAmount").value(5000))
				.andExpect(jsonPath("$.data.discountAmount").value(5000))
				.andExpect(jsonPath("$.data.totalAmount").value(15000));
		// 할인 전 상품 금액이 최소 금액(10,000원)보다 적다.
		preview(buyer, items(line(plugs, null)), null, 0)
				.andExpect(jsonPath("$.data.firstPurchaseDiscountAmount").value(0));
		// 최소 금액이 없으면 결제 금액이 100원은 남도록 깎는다.
		updateDiscount(business(false, 0, "ALL", "[]", true), firstPurchase(true, 5000, 0));
		preview(buyer, items(line(plugs, null)), null, 0)
				.andExpect(jsonPath("$.data.firstPurchaseDiscountAmount").value(4950))
				.andExpect(jsonPath("$.data.totalAmount").value(100));

		// 결제하지 않은 주문은 구매로 치지 않는다. 새 주문이 그 주문을 만료시키고 첫 구매 할인을 받는다.
		createOrder(buyer, items(line(shoes, null)), null, 0, 15000);
		String orderNo = createOrder(buyer, items(line(shoes, null)), null, 0, 15000);
		mockMvc.perform(get("/api/v1/orders/{orderNo}", orderNo).with(member(buyer)))
				.andExpect(jsonPath("$.data.firstPurchaseDiscountAmount").value(5000))
				.andExpect(jsonPath("$.data.items[0].discountAmount").value(5000));
		pay(buyer, orderNo, 15000);

		// 결제한 주문이 있으면 첫 구매가 아니다.
		preview(buyer, items(line(shoes, null)), null, 0)
				.andExpect(jsonPath("$.data.firstPurchaseDiscountAmount").value(0))
				.andExpect(jsonPath("$.data.totalAmount").value(20000));
	}

	@Test
	void 결제한_주문을_취소하면_적립금은_돌려주고_쿠폰은_쿠폰_설정대로_돌려준다() throws Exception {
		setShippingPolicy(3000, null);
		long sku = insertProductWithSku("안전모", 30000, null);
		long buyer = insertMember(null);
		long coupon = downloadNewCoupon(buyer, "AMOUNT", 2000, "");
		adjustPoints(buyer, 1000);
		updateCouponPolicy(true, true, false, true);

		String orderNo = createOrder(buyer, items(line(sku, null)), coupon, 1000, 30000);
		pay(buyer, orderNo, 30000);
		when(paymentGateway.cancel(eq(PAYMENT_KEY), anyString(), anyString()))
				.thenReturn(pg(orderNo, PgStatus.CANCELED, 30000));
		mockMvc.perform(post("/api/v1/orders/{orderNo}/cancel", orderNo).with(member(buyer)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("CANCELED"));

		myCouponStatusIs(buyer, coupon, "USED");
		mockMvc.perform(get("/api/v1/me/points").with(member(buyer)))
				.andExpect(jsonPath("$.data.balance").value(1000));
	}

	// ───────── 도우미 ─────────

	private static String line(long skuId, Long memberCouponId) {
		return "{\"skuId\":%d,\"quantity\":1,\"memberCouponId\":%s}".formatted(skuId, memberCouponId);
	}

	private static String items(String... lines) {
		return Arrays.stream(lines).collect(Collectors.joining(",", "[", "]"));
	}

	private ResultActions preview(long memberId, String items, Long memberCouponId, long points) throws Exception {
		return mockMvc.perform(post("/api/v1/orders/preview").with(member(memberId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"items":%s,"zipCode":"06236","memberCouponId":%s,"pointsToUse":%d}
						""".formatted(items, memberCouponId, points)));
	}

	private String createOrder(long memberId, String items, Long memberCouponId, long points, long amount)
			throws Exception {
		String body = mockMvc.perform(post("/api/v1/orders").with(member(memberId))
						.contentType(MediaType.APPLICATION_JSON).content("""
								{"items":%s,
								 "delivery":{"recipient":"홍길동","recipientPhone":"010-1234-5678","zipCode":"06236",
								             "address":"서울시 강남구 테헤란로 1","addressDetail":"101호","deliveryRequest":"문 앞"},
								 "memberCouponId":%s,"pointsToUse":%d}
								""".formatted(items, memberCouponId, points)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.amount").value(amount))
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.data.orderNo");
	}

	private void pay(long memberId, String orderNo, long amount) throws Exception {
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, amount)).thenReturn(pg(orderNo, PgStatus.DONE, amount));
		mockMvc.perform(post("/api/v1/payments/confirm").with(member(memberId)).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"paymentKey":"%s","orderId":"%s","amount":%d}
								""".formatted(PAYMENT_KEY, orderNo, amount)))
				.andExpect(status().isOk());
	}

	private PgPayment pg(String orderNo, PgStatus status, long amount) {
		long balance = status == PgStatus.CANCELED ? 0 : amount;
		return new PgPayment(PAYMENT_KEY, orderNo, status, amount, balance, "CARD", LocalDateTime.now());
	}

	private static Map<String, Object> option(String body, long memberCouponId) {
		List<Map<String, Object>> found = JsonPath.read(body,
				"$.data.availableCoupons[?(@.memberCouponId == " + memberCouponId + ")]");
		assertThat(found).hasSize(1);
		return found.get(0);
	}

	@SuppressWarnings("unchecked")
	private static List<Long> longs(Object values) {
		return ((List<Number>) values).stream().map(Number::longValue).toList();
	}

	/** 받기 쿠폰을 새로 만들어 회원이 받게 하고 받은 쿠폰 ID를 돌려준다. extra는 쿠폰 종류·대상 같은 JSON 필드 */
	private long downloadNewCoupon(long memberId, String benefitType, long value, String extra) throws Exception {
		LocalDate today = LocalDate.now();
		String coupon = """
				{"name":"할인 쿠폰","code":"D%s","benefitType":"%s","benefitValue":%d,"maxDiscountAmount":null,
				 "minimumOrderAmount":0,"issueMethod":"DOWNLOAD","issueLimit":null,"validityMode":"PERIOD",
				 "startsAt":"%s","endsAt":"%s","paused":false,"notice":"안내"%s}
				""".formatted(UUID.randomUUID().toString().substring(0, 8), benefitType, value, today,
				today.plusDays(5), extra);
		String created = mockMvc.perform(post("/api/v1/admin/coupons").with(admin())
						.contentType(MediaType.APPLICATION_JSON).content(coupon))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		long couponId = ((Number) JsonPath.read(created, "$.data.id")).longValue();
		String body = mockMvc.perform(post("/api/v1/me/coupons/{couponId}/download", couponId).with(member(memberId)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.data.id")).longValue();
	}

	private void myCouponStatusIs(long memberId, long memberCouponId, String status) throws Exception {
		mockMvc.perform(get("/api/v1/me/coupons").with(member(memberId)))
				.andExpect(jsonPath("$.data[?(@.id == " + memberCouponId + ")].status").value(status));
	}

	private void adjustPoints(long memberId, long amount) throws Exception {
		mockMvc.perform(post("/api/v1/admin/points").with(admin()).header("Idempotency-Key", UUID.randomUUID())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"memberId\":%d,\"amount\":%d,\"reason\":\"보상\",\"description\":null}"
								.formatted(memberId, amount)))
				.andExpect(status().isCreated());
	}

	private void setShippingPolicy(long shippingFee, Long freeShippingThreshold) throws Exception {
		mockMvc.perform(put("/api/v1/admin/shipping-policy").with(admin()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"shippingFee\":%d,\"freeShippingThreshold\":%s}"
								.formatted(shippingFee, freeShippingThreshold)))
				.andExpect(status().isOk());
	}

	private void updateDiscount(String business, String firstPurchase) throws Exception {
		mockMvc.perform(put("/api/v1/admin/discount-policy").with(admin()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"business\":%s,\"firstPurchase\":%s}".formatted(business, firstPurchase)))
				.andExpect(status().isOk());
	}

	private static String business(boolean enabled, int rate, String scope, String categoryIds,
			boolean couponStacking) {
		return "{\"enabled\":%s,\"rate\":%d,\"scope\":\"%s\",\"categoryIds\":%s,\"couponStacking\":%s}"
				.formatted(enabled, rate, scope, categoryIds, couponStacking);
	}

	/** 정액 첫 구매 할인. 쿠폰과 함께 할인한다. */
	private static String firstPurchase(boolean enabled, long amount, long minimumOrderAmount) {
		return ("{\"enabled\":%s,\"benefitType\":\"AMOUNT\",\"benefitValue\":%d,\"maxDiscountAmount\":null,"
				+ "\"minimumOrderAmount\":%d,\"couponStacking\":true}").formatted(enabled, amount, minimumOrderAmount);
	}

	private void updateCouponPolicy(boolean combine, boolean withPoints, boolean onCancel, boolean onReturn)
			throws Exception {
		mockMvc.perform(put("/api/v1/admin/coupon-policy").with(admin()).contentType(MediaType.APPLICATION_JSON)
						.content(("{\"allowProductAndOrderCoupon\":%s,\"allowCouponWithPoints\":%s,"
								+ "\"restoreOnCancel\":%s,\"restoreOnFullReturn\":%s}")
								.formatted(combine, withPoints, onCancel, onReturn)))
				.andExpect(status().isOk());
	}

	private long createCategory(Long parentId) throws Exception {
		String body = mockMvc.perform(post("/api/v1/admin/categories").with(admin())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"보호구\",\"slug\":\"c-%s\",\"parentId\":%s}"
								.formatted(UUID.randomUUID().toString().substring(0, 8), parentId)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.data.id")).longValue();
	}

	/** 회원을 만든다. businessStatus가 APPROVED면 승인한 사업자 회원 */
	private long insertMember(String businessStatus) {
		String email = UUID.randomUUID() + "@example.com";
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, business_status, created_at, updated_at)
				values (?, 'not-used', '구매자', 'USER', 'ACTIVE', ?, now(), now())
				""", email, businessStatus);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	/** 옵션 하나짜리 상품을 만들고 옵션 ID를 돌려준다. */
	private long insertProductWithSku(String name, long price, Long categoryId) {
		jdbcTemplate.update("""
				insert into product (name, base_price, price_visible, status, category_id, created_at, updated_at)
				values (?, ?, true, 'ON_SALE', ?, now(), now())
				""", name, price, categoryId);
		Long productId = jdbcTemplate.queryForObject("select max(id) from product where name = ?", Long.class, name);
		jdbcTemplate.update("""
				insert into product_sku (product_id, option_name, price, stock, version) values (?, '기본', ?, 10, 0)
				""", productId, price);
		return jdbcTemplate.queryForObject("select id from product_sku where product_id = ?", Long.class, productId);
	}

	private long productOf(long skuId) {
		return jdbcTemplate.queryForObject("select product_id from product_sku where id = ?", Long.class, skuId);
	}

	private long orderId(String orderNo) {
		return jdbcTemplate.queryForObject("select id from orders where order_no = ?", Long.class, orderNo);
	}

	private RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}

	private RequestPostProcessor admin() {
		return jwt().jwt(token -> token.subject(String.valueOf(ADMIN_ID)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}
}
