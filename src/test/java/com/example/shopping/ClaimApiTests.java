package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.claim.service.ClaimRefundScheduler;
import com.example.shopping.domain.payment.gateway.BankAccountVerifier;
import com.example.shopping.domain.payment.gateway.PaymentGateway;
import com.example.shopping.domain.payment.gateway.PgPayment;
import com.example.shopping.domain.payment.gateway.PgPayment.PgStatus;
import com.example.shopping.domain.payment.gateway.PgRejectedException;
import com.example.shopping.domain.payment.gateway.PgUnavailableException;
import com.example.shopping.domain.payment.gateway.PgVirtualAccount;
import com.example.shopping.domain.payment.gateway.RefundAccount;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

/**
 * 취소·반품·교환 신청(#258): 고객 신청 규칙, 관리자 처리(처리 중·거절·완료), 반품 부분 환불(쿠폰 할인·적립금 나눠 붙이기, 배송비),
 * 취소 신청 자동 완료, PG 결과를 모를 때 보정. 결제·취소까지 보려고 OrderPaymentTests와 같은 설정(가짜 PG)으로 띄운다.
 */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:claim-api-tests;MODE=MySQL",
		"app.alert.emails=ops@eum-shopping.test, dev@eum-shopping.test"})
@Import(RecordingEmailSender.Config.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ClaimApiTests {

	private static final String PAYMENT_KEY = "pay-key-claim";
	private static final long ADMIN_ID = 900L;
	private static final String REFUND_REASON = "반품 환불";
	/** 비공개 증빙 사진의 임시 주소(로컬 저장소). %s는 저장 위치(private/…) */
	private static final String PRIVATE_URL = "/files/\\Q%s\\E\\?expires=\\d+&signature=[0-9a-f]{64}";
	private static final String RETURN_INFO = """
			"returnMethod":"PICKUP",
			"returnAddress":{"recipient":"홍길동","recipientPhone":"010-1234-5678","zipCode":"06236",
			                 "address":"서울시 강남구 테헤란로 1","addressDetail":"101호"}""";
	private static final String REFUND_ACCOUNT = """
			"refundAccount":{"bankCode":"20","accountNumber":"1002-123-456789","holderName":"홍길동"}""";

	private long buyer;
	private long other;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private ClaimRefundScheduler claimRefundScheduler;

	@Autowired
	private com.example.shopping.domain.claim.repository.ClaimAttachmentImageReferences claimAttachmentImageReferences;

	@MockitoBean
	private PaymentGateway paymentGateway;

	@MockitoBean
	private BankAccountVerifier bankAccountVerifier;

	@BeforeEach
	void setUp() throws Exception {
		// 정기 작업 잠금 표는 Flyway가 만들고, 테스트(H2, 엔티티로 만든 표)에는 없다.
		jdbcTemplate.execute("""
				CREATE TABLE IF NOT EXISTS scheduler_lock (
					lock_name VARCHAR(100) PRIMARY KEY,
					lock_until TIMESTAMP(6) NOT NULL,
					lock_owner VARCHAR(36),
					last_order_id BIGINT NOT NULL DEFAULT 0
				)
				""");
		buyer = insertMember();
		other = insertMember();
		// 배송비 3,000원(무료배송 없음), 반품 배송비 3,000원, 교환 배송비 6,000원, 여러 상품 반품은 배송비 한 번
		mockMvc.perform(put("/api/v1/admin/shipping-policy").with(admin()).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"shippingFee":3000,"freeShippingThreshold":null,"returnShippingFee":3000,
								 "exchangeShippingFee":6000,"combineReturnShipping":true}
								"""))
				.andExpect(status().isOk());
	}

	@Test
	void 반품은_배송된_주문의_남은_수량까지_신청하고_처리_중인_신청은_주문마다_하나다() throws Exception {
		long sku = insertProductWithSku("반품 신청 상품", 15000, 10);
		String orderNo = orderAndPay(buyer, items(sku, 2), null, 0);
		long itemId = orderItemIds(orderNo).get(0);

		// 배송 전에는 반품·교환을, 배송 뒤에는 취소를 신청할 수 없다.
		claim(buyer, orderNo, returnClaim(itemId, 1)).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_NOT_ALLOWED"));
		deliver(orderNo);
		claim(buyer, orderNo, cancelClaim("")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_NOT_ALLOWED"));

		claimExpecting(orderNo, """
				{"type":"RETURN","reason":"단순 변심","description":"사이즈가 맞지 않아요",
				 "items":[{"orderItemId":%d,"quantity":1}]}
				""".formatted(itemId), 400, "CLAIM_RETURN_INFO_REQUIRED");
		claimExpecting(orderNo, """
				{"type":"RETURN","reason":"단순 변심","description":"사이즈가 맞지 않아요",%s}
				""".formatted(RETURN_INFO), 400, "CLAIM_ITEMS_REQUIRED");
		claimExpecting(orderNo, returnClaim(itemId + 10_000, 1), 400, "CLAIM_ITEM_INVALID");
		claimExpecting(orderNo, returnClaim(itemId, 3), 400, "CLAIM_QUANTITY_EXCEEDED");
		// 같은 품목을 두 번 보내면 수량을 더한다(1 + 2 > 2).
		claimExpecting(orderNo, """
				{"type":"RETURN","reason":"단순 변심","description":"사이즈가 맞지 않아요",%s,
				 "items":[{"orderItemId":%d,"quantity":1},{"orderItemId":%d,"quantity":2}]}
				""".formatted(RETURN_INFO, itemId, itemId), 400, "CLAIM_QUANTITY_EXCEEDED");
		// 남의 주문은 없는 주문과 같다.
		claim(other, orderNo, returnClaim(itemId, 1)).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));

		long claimId = claimId(claim(buyer, orderNo, """
				{"type":"RETURN","reason":"단순 변심","description":" 사이즈가 맞지 않아요 ",%s,
				 "items":[{"orderItemId":%d,"quantity":1}],
				 "attachments":[{"fileName":"photo.jpg","mimeType":"image/jpeg","sizeBytes":123456}]}
				""".formatted(RETURN_INFO, itemId))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.orderNo").value(orderNo))
				.andExpect(jsonPath("$.data.type").value("RETURN"))
				.andExpect(jsonPath("$.data.status").value("REQUESTED"))
				.andExpect(jsonPath("$.data.description").value("사이즈가 맞지 않아요"))
				.andExpect(jsonPath("$.data.items[0].orderItemId").value(itemId))
				.andExpect(jsonPath("$.data.items[0].skuId").value(sku))
				.andExpect(jsonPath("$.data.items[0].productName").value("반품 신청 상품"))
				.andExpect(jsonPath("$.data.items[0].orderPrice").value(15000))
				.andExpect(jsonPath("$.data.items[0].quantity").value(1))
				.andExpect(jsonPath("$.data.returnMethod").value("PICKUP"))
				.andExpect(jsonPath("$.data.returnAddress.recipientPhone").value("01012345678"))
				.andExpect(jsonPath("$.data.attachments[0].fileName").value("photo.jpg"))
				.andExpect(jsonPath("$.data.attachments[0].sizeBytes").value(123456))
				.andExpect(jsonPath("$.data.refundAmount").value(0))
				.andExpect(jsonPath("$.data.completedAt").doesNotExist()));
		claimExpecting(orderNo, returnClaim(itemId, 1), 409, "CLAIM_IN_PROGRESS");

		mockMvc.perform(get("/api/v1/me/claims").with(member(buyer)))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].id").value(claimId));
		mockMvc.perform(get("/api/v1/me/claims").param("orderNo", "20990101-NONE").with(member(buyer)))
				.andExpect(jsonPath("$.data.totalElements").value(0));
		mockMvc.perform(get("/api/v1/me/claims").with(member(other)))
				.andExpect(jsonPath("$.data.totalElements").value(0));

		mockMvc.perform(get("/api/v1/admin/claims").param("type", "RETURN").param("status", "REQUESTED")
						.param("memberId", String.valueOf(buyer)).with(admin()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].orderId").value(orderId(orderNo)))
				.andExpect(jsonPath("$.data.content[0].returnAddress.recipient").value("홍길동"))
				.andExpect(jsonPath("$.data.content[0].statusHistory").doesNotExist());
		mockMvc.perform(get("/api/v1/admin/claims").param("type", "EXCHANGE").with(admin()))
				.andExpect(jsonPath("$.data.totalElements").value(0));
		mockMvc.perform(get("/api/v1/admin/claims/{claimId}", claimId).with(admin()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.memberId").value(buyer))
				.andExpect(jsonPath("$.data.statusHistory[0].status").value("REQUESTED"))
				.andExpect(jsonPath("$.data.statusHistory[0].note").value("구매자 신청 접수"));
		mockMvc.perform(get("/api/v1/admin/claims/{claimId}", claimId + 10_000).with(admin()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CLAIM_NOT_FOUND"));
	}

	@Test
	void 증빙_사진은_비공개로_붙이고_신청한_회원과_관리자에게만_임시_주소로_보여_준다() throws Exception {
		long sku = insertProductWithSku("사진 첨부 상품", 15000, 10);
		String orderNo = orderAndPay(buyer, items(sku, 1), null, 0);
		deliver(orderNo);
		long itemId = orderItemIds(orderNo).get(0);
		byte[] jpeg = com.example.shopping.support.TestImages.jpeg();
		String mine = uploadedFileKey(buyer, jpeg, "CLAIM");
		String others = uploadedFileKey(other, jpeg, "CLAIM");
		// 리뷰용(공개)으로 올린 사진은 증빙으로 붙일 수 없다(#286).
		String reviewPhoto = uploadedFileKey(buyer, jpeg, "REVIEW");
		String storageKey = jdbcTemplate.queryForObject("select storage_key from customer_upload where file_key = ?",
				String.class, mine);
		String attachments = """
				"items":[{"orderItemId":%d,"quantity":1}],
				"attachments":[{"fileName":"damage.jpg","mimeType":"image/jpeg","sizeBytes":10,"fileKey":"%s"},
				               {"fileName":"memo.pdf","mimeType":"application/pdf","sizeBytes":20}]
				""";

		for (String invalid : List.of(others, reviewPhoto)) {
			claimExpecting(orderNo, """
					{"type":"RETURN","reason":"상품 불량","description":"흠집이 있어요",%s,%s}
					""".formatted(RETURN_INFO, attachments.formatted(itemId, invalid)), 400, "UPLOAD_FILE_KEY_INVALID");
		}
		String body = claim(buyer, orderNo, """
				{"type":"RETURN","reason":"상품 불량","description":"흠집이 있어요",%s,%s}
				""".formatted(RETURN_INFO, attachments.formatted(itemId, mine)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.attachments[0].fileName").value("damage.jpg"))
				.andExpect(jsonPath("$.data.attachments[0].fileKey").value(mine))
				.andExpect(jsonPath("$.data.attachments[0].url").value(org.hamcrest.Matchers.matchesPattern(
						PRIVATE_URL.formatted(storageKey))))
				.andExpect(jsonPath("$.data.attachments[0].urlExpiresAt").isString())
				// fileKey 없이 정보만 보낸 첨부는 예전처럼 저장하고 주소가 없다.
				.andExpect(jsonPath("$.data.attachments[1].fileName").value("memo.pdf"))
				.andExpect(jsonPath("$.data.attachments[1].url").doesNotExist())
				.andReturn().getResponse().getContentAsString();
		long claimId = ((Number) JsonPath.read(body, "$.data.id")).longValue();
		String url = JsonPath.read(body, "$.data.attachments[0].url");
		mockMvc.perform(get(url).with(anonymous()))
				.andExpect(status().isOk())
				.andExpect(content().bytes(jpeg));

		// 신청 목록과 관리자 상세도 볼 때마다 임시 주소를 새로 만든다.
		mockMvc.perform(get("/api/v1/me/claims").with(member(buyer)))
				.andExpect(jsonPath("$.data.content[0].attachments[0].url").value(org.hamcrest.Matchers.matchesPattern(
						PRIVATE_URL.formatted(storageKey))));
		mockMvc.perform(get("/api/v1/admin/claims/{claimId}", claimId).with(admin()))
				.andExpect(jsonPath("$.data.attachments[0].url").value(org.hamcrest.Matchers.matchesPattern(
						PRIVATE_URL.formatted(storageKey))))
				.andExpect(jsonPath("$.data.attachments[0].urlExpiresAt").isString());
		mockMvc.perform(get("/api/v1/admin/claims").with(admin()))
				.andExpect(jsonPath("$.data.content[0].attachments[0].url").value(org.hamcrest.Matchers.matchesPattern(
						PRIVATE_URL.formatted(storageKey))));
		entityManager.flush();
		assertThat(jdbcTemplate.queryForObject("select used_for from customer_upload where file_key = ?", String.class,
				mine)).isEqualTo("CLAIM");
		// 공개 주소는 남기지 않고 저장 위치만 남긴다. 참조 없는 이미지 정리는 이 파일을 지우지 않는다.
		assertThat(jdbcTemplate.queryForList("select url from order_claim_attachment where file_key = ?", String.class,
				mine)).containsExactly((String) null);
		assertThat(claimAttachmentImageReferences.findAllPrivateKeys()).contains(storageKey);
	}

	private String uploadedFileKey(long memberId, byte[] content, String purpose) throws Exception {
		String body = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
						.multipart("/api/v1/me/uploads")
						.file(new org.springframework.mock.web.MockMultipartFile("file", "photo.jpg", "image/jpeg", content))
						.param("purpose", purpose)
						.with(member(memberId)))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.data.fileKey");
	}

	@Test
	void 나눠_반품하면_쿠폰_할인과_적립금을_나눠_붙여_부분_환불하고_모두_반품하면_쿠폰을_돌려준다() throws Exception {
		long first = insertProductWithSku("반품 상품 A", 10000, 10);
		long second = insertProductWithSku("반품 상품 B", 20000, 10);
		long coupon = downloadNewCoupon(buyer, 3000);
		adjustPoints(buyer, 2000);
		// 상품 30,000원 - 쿠폰 3,000원 - 적립금 2,000원 + 배송비 3,000원 = 28,000원
		String orderNo = orderAndPay(buyer, items(first, 1, second, 1), coupon, 2000);
		assertThat(totalOf(orderNo)).isEqualTo(28000);
		deliver(orderNo);
		List<Long> itemIds = orderItemIds(orderNo);

		long firstClaim = claimId(claim(buyer, orderNo, returnClaim(itemIds.get(0), 1)));
		updateClaim(firstClaim, """
				{"status":"PROCESSING","adminMemo":"회수 완료"}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PROCESSING"))
				.andExpect(jsonPath("$.data.adminMemo").value("회수 완료"));

		// 10,000원 반품(고객 사유): 혜택 5,000원 × 1/3 = 1,666원(적립금 666원 + 쿠폰 할인 1,000원),
		// 결제 수단 10,000 - 1,666 - 반품 배송비 3,000 = 5,334원
		when(paymentGateway.cancelPartial(eq(PAYMENT_KEY), eq(REFUND_REASON), anyString(), eq(5334L), isNull()))
				.thenReturn(pg(orderNo, PgStatus.OTHER, 28000, 22666));
		complete(firstClaim, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("COMPLETED"))
				.andExpect(jsonPath("$.data.refundStatus").value("DONE"))
				.andExpect(jsonPath("$.data.refundAmount").value(5334))
				.andExpect(jsonPath("$.data.refundPoints").value(666))
				.andExpect(jsonPath("$.data.shippingFee").value(3000))
				.andExpect(jsonPath("$.data.couponDiscountShare").value(1000))
				.andExpect(jsonPath("$.data.shippingFeeRefund").value(0))
				.andExpect(jsonPath("$.data.restock").value(true))
				.andExpect(jsonPath("$.data.completedAt").isNotEmpty())
				.andExpect(jsonPath("$.data.statusHistory[2].status").value("COMPLETED"));
		assertThat(stockOf(first)).isEqualTo(10);
		assertThat(salesCountOf(first)).isZero();
		pointBalanceIs(666);
		myCouponStatusIs(coupon, "USED");
		mockMvc.perform(get("/api/v1/orders/{orderNo}", orderNo).with(member(buyer)))
				.andExpect(jsonPath("$.data.status").value("DELIVERED"))
				.andExpect(jsonPath("$.data.items[0].returnedQuantity").value(1))
				.andExpect(jsonPath("$.data.items[0].status").value("RETURNED"))
				.andExpect(jsonPath("$.data.items[1].returnedQuantity").value(0))
				.andExpect(jsonPath("$.data.items[1].status").value("ORDERED"))
				.andExpect(jsonPath("$.data.payment.balanceAmount").value(22666));
		mockMvc.perform(get("/api/v1/me/claims").param("orderNo", orderNo).with(member(buyer)))
				.andExpect(jsonPath("$.data.content[0].refundAmount").value(5334))
				.andExpect(jsonPath("$.data.content[0].refundPoints").value(666))
				.andExpect(jsonPath("$.data.content[0].shippingFee").value(3000));
		// 같은 신청은 두 번 완료하지 않는다.
		complete(firstClaim, null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_STATUS_CHANGE_NOT_ALLOWED"));

		// 남은 20,000원을 판매자 사유로 반품: 나머지 혜택 3,334원(적립금 1,334원), 처음 배송비 3,000원까지 돌려준다.
		long secondClaim = claimId(claim(buyer, orderNo, returnClaim(itemIds.get(1), 1)));
		when(paymentGateway.cancelPartial(eq(PAYMENT_KEY), eq(REFUND_REASON), anyString(), eq(19666L), isNull()))
				.thenReturn(pg(orderNo, PgStatus.OTHER, 28000, 3000));
		complete(secondClaim, """
				{"buyerPaysShipping":false,"restock":false}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.refundAmount").value(19666))
				.andExpect(jsonPath("$.data.refundPoints").value(1334))
				.andExpect(jsonPath("$.data.shippingFee").value(0))
				.andExpect(jsonPath("$.data.couponDiscountShare").value(2000))
				.andExpect(jsonPath("$.data.shippingFeeRefund").value(3000))
				.andExpect(jsonPath("$.data.restock").value(false));
		assertThat(stockOf(second)).isEqualTo(9);
		assertThat(salesCountOf(second)).isZero();
		pointBalanceIs(2000);
		myCouponStatusIs(coupon, "AVAILABLE");

		// 모두 반품한 주문에는 더 신청할 수 없다.
		claimExpecting(orderNo, returnClaim(itemIds.get(0), 1), 400, "CLAIM_QUANTITY_EXCEEDED");
	}

	@Test
	void 상품_쿠폰을_쓴_주문은_반품한_상품에_붙은_할인만_빼고_모두_반품해도_쿠폰_설정대로_쿠폰을_돌려준다() throws Exception {
		long first = insertProductWithSku("반품 상품 A", 10000, 10);
		long second = insertProductWithSku("반품 상품 B", 20000, 10);
		long productCoupon = downloadNewCoupon(buyer, 4000, ",\"couponType\":\"PRODUCT\",\"targetType\":\"PRODUCTS\","
				+ "\"productIds\":[" + productOf(second) + "]");
		mockMvc.perform(put("/api/v1/admin/coupon-policy").with(admin()).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"allowProductAndOrderCoupon":true,"allowCouponWithPoints":true,"restoreOnCancel":true,
								 "restoreOnFullReturn":false}
								"""))
				.andExpect(status().isOk());
		// 상품 30,000원 - B의 상품 쿠폰 4,000원 + 배송비 3,000원 = 29,000원
		String orderNo = orderAndPay(buyer, items(first, 1) + ","
				+ "{\"skuId\":%d,\"quantity\":1,\"memberCouponId\":%d}".formatted(second, productCoupon), null, 0);
		assertThat(totalOf(orderNo)).isEqualTo(29000);
		deliver(orderNo);
		List<Long> itemIds = orderItemIds(orderNo);

		// A만 반품(고객 사유): A에는 할인이 없어 10,000 - 반품 배송비 3,000 = 7,000원
		long firstClaim = claimId(claim(buyer, orderNo, returnClaim(itemIds.get(0), 1)));
		refundPreview(firstClaim, null)
				.andExpect(jsonPath("$.data.refundAmount").value(7000))
				.andExpect(jsonPath("$.data.couponDiscountShare").value(0));
		when(paymentGateway.cancelPartial(eq(PAYMENT_KEY), eq(REFUND_REASON), anyString(), eq(7000L), isNull()))
				.thenReturn(pg(orderNo, PgStatus.OTHER, 29000, 22000));
		complete(firstClaim, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.refundAmount").value(7000))
				.andExpect(jsonPath("$.data.couponDiscountShare").value(0));

		// 남은 B를 판매자 사유로 반품: 상품 쿠폰 4,000원을 빼고 처음 배송비 3,000원까지 돌려준다.
		long secondClaim = claimId(claim(buyer, orderNo, returnClaim(itemIds.get(1), 1)));
		refundPreview(secondClaim, "false")
				.andExpect(jsonPath("$.data.refundAmount").value(19000))
				.andExpect(jsonPath("$.data.couponDiscountShare").value(4000))
				.andExpect(jsonPath("$.data.couponRestored").value(false));
		when(paymentGateway.cancelPartial(eq(PAYMENT_KEY), eq(REFUND_REASON), anyString(), eq(19000L), isNull()))
				.thenReturn(pg(orderNo, PgStatus.OTHER, 29000, 3000));
		complete(secondClaim, """
				{"buyerPaysShipping":false,"restock":true}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.refundAmount").value(19000))
				.andExpect(jsonPath("$.data.couponDiscountShare").value(4000))
				.andExpect(jsonPath("$.data.shippingFeeRefund").value(3000));
		// 전체 반품 때 쿠폰을 돌려주지 않는 설정이다.
		myCouponStatusIs(productCoupon, "USED");
	}

	@Test
	void 취소_신청은_주문_전체이고_관리자가_완료하면_주문을_취소해_적립금을_돌려준다() throws Exception {
		long sku = insertProductWithSku("취소 신청 상품", 10000, 10);
		adjustPoints(buyer, 1000);
		String orderNo = orderAndPay(buyer, items(sku, 2), null, 1000);
		long itemId = orderItemIds(orderNo).get(0);

		claimExpecting(orderNo, cancelClaim(",\"items\":[{\"orderItemId\":" + itemId + ",\"quantity\":1}]"), 400,
				"CLAIM_PARTIAL_CANCEL_NOT_SUPPORTED");
		long claimId = claimId(claim(buyer, orderNo, cancelClaim(""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.type").value("CANCEL"))
				.andExpect(jsonPath("$.data.items[0].quantity").value(2))
				.andExpect(jsonPath("$.data.returnMethod").doesNotExist())
				.andExpect(jsonPath("$.data.returnAddress").doesNotExist()));

		when(paymentGateway.cancel(eq(PAYMENT_KEY), anyString(), anyString()))
				.thenReturn(pg(orderNo, PgStatus.CANCELED, 22000, 0));
		complete(claimId, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("COMPLETED"))
				.andExpect(jsonPath("$.data.statusHistory[1].note").value("주문 취소·만료로 완료"));
		verify(paymentGateway).cancel(eq(PAYMENT_KEY), eq("고객 취소 신청: 단순 변심"), anyString());
		assertThat(statusOf(orderNo)).isEqualTo("CANCELED");
		assertThat(stockOf(sku)).isEqualTo(10);
		pointBalanceIs(1000);
	}

	@Test
	void 고객이_바로_취소하거나_주문이_만료되면_처리_중인_취소_신청도_완료된다() throws Exception {
		long sku = insertProductWithSku("자동 완료 상품", 10000, 10);
		String paid = orderAndPay(buyer, items(sku, 1), null, 0);
		long paidClaim = claimId(claim(buyer, paid, cancelClaim("")));
		when(paymentGateway.cancel(eq(PAYMENT_KEY), anyString(), anyString()))
				.thenReturn(pg(paid, PgStatus.CANCELED, 13000, 0));
		mockMvc.perform(post("/api/v1/orders/{orderNo}/cancel", paid).with(member(buyer)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("CANCELED"));
		claimStatusIs(paidClaim, "COMPLETED");

		// 결제 전 주문은 새 주문을 만들면 만료되고, 그 주문의 취소 신청도 완료된다.
		String pending = createOrder(buyer, items(sku, 1), null, 0);
		long pendingClaim = claimId(claim(buyer, pending, cancelClaim("")));
		createOrder(buyer, items(sku, 1), null, 0);
		assertThat(statusOf(pending)).isEqualTo("EXPIRED");
		claimStatusIs(pendingClaim, "COMPLETED");
	}

	@Test
	void 교환은_재고와_결제를_그대로_두고_거절한_신청은_다시_바꿀_수_없다() throws Exception {
		long sku = insertProductWithSku("교환 상품", 10000, 10);
		String orderNo = orderAndPay(buyer, items(sku, 2), null, 0);
		deliver(orderNo);
		long itemId = orderItemIds(orderNo).get(0);

		long exchange = claimId(claim(buyer, orderNo, """
				{"type":"EXCHANGE","reason":"사이즈 교환","description":"L로 바꿔 주세요",%s,
				 "items":[{"orderItemId":%d,"quantity":1}]}
				""".formatted(RETURN_INFO, itemId)));
		updateClaim(exchange, "{\"status\":\"COMPLETED\"}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("CLAIM_COMPLETE_SEPARATELY"));
		complete(exchange, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("COMPLETED"))
				.andExpect(jsonPath("$.data.shippingFee").value(6000))
				.andExpect(jsonPath("$.data.refundAmount").value(0));
		assertThat(stockOf(sku)).isEqualTo(8);
		verify(paymentGateway, never()).cancelPartial(anyString(), anyString(), anyString(), anyLong(), any());

		long rejected = claimId(claim(buyer, orderNo, returnClaim(itemId, 1)));
		updateClaim(rejected, """
				{"status":"REJECTED","adminMemo":"사용한 흔적이 있어 반품 불가"}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("REJECTED"))
				.andExpect(jsonPath("$.data.statusHistory[1].note").value("관리자 상태 변경"));
		updateClaim(rejected, "{\"status\":\"PROCESSING\"}").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_STATUS_CHANGE_NOT_ALLOWED"));
		complete(rejected, null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_STATUS_CHANGE_NOT_ALLOWED"));
		mockMvc.perform(get("/api/v1/me/claims").with(member(buyer)))
				.andExpect(jsonPath("$.data.content[0].status").value("REJECTED"))
				.andExpect(jsonPath("$.data.content[0].adminMemo").doesNotExist());

		// 거절한 뒤에는 다시 신청할 수 있다.
		claim(buyer, orderNo, returnClaim(itemId, 2)).andExpect(status().isCreated());

		// 내 신청 목록은 최근 신청부터다. 정렬(sort)은 받지 않으므로 응답 필드 이름(requestedAt)이나 다른 순서를 보내도
		// 400이 아니라 최근 신청부터 돌려준다(#279, 웹 마이페이지가 sort=requestedAt,desc를 보낸다).
		for (String sort : List.of("requestedAt,desc", "id,asc")) {
			mockMvc.perform(get("/api/v1/me/claims").param("page", "0").param("size", "20").param("sort", sort)
							.with(member(buyer)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.data.page").value(0))
					.andExpect(jsonPath("$.data.size").value(20))
					.andExpect(jsonPath("$.data.content[*].status").value(contains("REQUESTED", "REJECTED", "COMPLETED")));
		}
	}

	@Test
	void PG가_반품_환불을_거절하면_환불_전으로_되돌려_다시_완료할_수_있다() throws Exception {
		long sku = insertProductWithSku("환불 거절 상품", 10000, 10);
		String orderNo = orderAndPay(buyer, items(sku, 2), null, 0);
		deliver(orderNo);
		long claimId = claimId(claim(buyer, orderNo, returnClaim(orderItemIds(orderNo).get(0), 1)));

		// 10,000 - 반품 배송비 3,000 = 7,000원
		when(paymentGateway.cancelPartial(eq(PAYMENT_KEY), eq(REFUND_REASON), anyString(), eq(7000L), isNull()))
				.thenThrow(new PgRejectedException("NOT_CANCELABLE_AMOUNT", null))
				.thenReturn(pg(orderNo, PgStatus.OTHER, 23000, 16000));
		when(paymentGateway.findByOrderNo(orderNo)).thenReturn(Optional.of(pg(orderNo, PgStatus.DONE, 23000, 23000)));
		complete(claimId, null).andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value("CLAIM_REFUND_FAILED"));
		mockMvc.perform(get("/api/v1/admin/claims/{claimId}", claimId).with(admin()))
				.andExpect(jsonPath("$.data.status").value("REQUESTED"))
				.andExpect(jsonPath("$.data.refundStatus").doesNotExist())
				.andExpect(jsonPath("$.data.refundAmount").value(0))
				.andExpect(jsonPath("$.data.restock").doesNotExist());
		assertThat(stockOf(sku)).isEqualTo(8);

		complete(claimId, null).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("COMPLETED"))
				.andExpect(jsonPath("$.data.refundAmount").value(7000));
		assertThat(stockOf(sku)).isEqualTo(9);
	}

	@Test
	void 가상계좌_반품은_환불_계좌가_필요하고_PG_결과를_모르면_보정_작업이_같은_키로_다시_보내_마무리한다() throws Exception {
		long sku = insertProductWithSku("가상계좌 반품 상품", 10000, 10);
		String orderNo = orderAndPayWithVirtualAccount(buyer, items(sku, 2));
		deliver(orderNo);
		long itemId = orderItemIds(orderNo).get(0);

		claimExpecting(orderNo, returnClaim(itemId, 1), 400, "REFUND_ACCOUNT_REQUIRED");
		long claimId = claimId(claim(buyer, orderNo, """
				{"type":"RETURN","reason":"단순 변심","description":"마음이 바뀌었어요",%s,%s,
				 "items":[{"orderItemId":%d,"quantity":1}]}
				""".formatted(RETURN_INFO, REFUND_ACCOUNT, itemId)));
		assertThat(refundAccountRows()).isEqualTo(1);

		RefundAccount account = new RefundAccount("20", "1002123456789", "홍길동");
		when(paymentGateway.cancelPartial(eq(PAYMENT_KEY), eq(REFUND_REASON), anyString(), eq(7000L), eq(account)))
				.thenThrow(new PgUnavailableException("응답 없음", null))
				.thenReturn(virtualAccountPg(orderNo, PgStatus.OTHER, 23000, 16000));
		when(paymentGateway.findByOrderNo(orderNo))
				.thenReturn(Optional.of(virtualAccountPg(orderNo, PgStatus.DONE, 23000, 23000)));
		complete(claimId, null).andExpect(status().isAccepted())
				.andExpect(jsonPath("$.code").value("CLAIM_REFUND_PENDING_CONFIRMATION"));
		mockMvc.perform(get("/api/v1/admin/claims/{claimId}", claimId).with(admin()))
				.andExpect(jsonPath("$.data.status").value("REQUESTED"))
				.andExpect(jsonPath("$.data.refundStatus").value("REQUESTED"))
				.andExpect(jsonPath("$.data.refundAmount").value(7000));
		// 고객에게는 완료 전까지 금액을 보여 주지 않는다.
		mockMvc.perform(get("/api/v1/me/claims").with(member(buyer)))
				.andExpect(jsonPath("$.data.content[0].refundAmount").value(0));
		updateClaim(claimId, "{\"status\":\"REJECTED\"}").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_REFUND_IN_PROGRESS"));
		complete(claimId, null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_REFUND_IN_PROGRESS"));

		// 5분이 지나기 전에는 보정 작업이 건드리지 않는다.
		claimRefundScheduler.reconcileClaimRefunds();
		verify(paymentGateway, times(1)).cancelPartial(anyString(), anyString(), anyString(), anyLong(), any());

		jdbcTemplate.update("update order_claim set refund_requested_at = ? where id = ?",
				LocalDateTime.now().minusMinutes(10), claimId);
		claimRefundScheduler.reconcileClaimRefunds();

		ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
		verify(paymentGateway, times(2)).cancelPartial(eq(PAYMENT_KEY), eq(REFUND_REASON), keys.capture(), eq(7000L),
				eq(account));
		assertThat(keys.getAllValues().get(1)).isEqualTo(keys.getAllValues().get(0)).startsWith("claim-refund-");
		mockMvc.perform(get("/api/v1/admin/claims/{claimId}", claimId).with(admin()))
				.andExpect(jsonPath("$.data.status").value("COMPLETED"))
				.andExpect(jsonPath("$.data.refundStatus").value("DONE"));
		mockMvc.perform(get("/api/v1/orders/{orderNo}", orderNo).with(member(buyer)))
				.andExpect(jsonPath("$.data.payment.balanceAmount").value(16000))
				.andExpect(jsonPath("$.data.items[0].returnedQuantity").value(1));
		assertThat(stockOf(sku)).isEqualTo(9);
		assertThat(refundAccountRows()).isZero();
	}

	// ───────── 도우미 ─────────

	@Test
	void 고객은_접수_상태의_신청만_철회하고_철회하면_다시_신청할_수_있다() throws Exception {
		long sku = insertProductWithSku("철회 상품", 10000, 10);
		String orderNo = orderAndPay(buyer, items(sku, 2), null, 0);
		deliver(orderNo);
		long itemId = orderItemIds(orderNo).get(0);

		long first = claimId(claim(buyer, orderNo, returnClaim(itemId, 1)));
		withdraw(other, first).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CLAIM_NOT_FOUND"));
		withdraw(buyer, first)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("WITHDRAWN"));
		mockMvc.perform(get("/api/v1/admin/claims/{claimId}", first).with(admin()))
				.andExpect(jsonPath("$.data.status").value("WITHDRAWN"))
				.andExpect(jsonPath("$.data.statusHistory[1].note").value("구매자 철회"));
		withdraw(buyer, first).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_WITHDRAW_NOT_ALLOWED"));
		complete(first, null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_STATUS_CHANGE_NOT_ALLOWED"));

		// 철회한 뒤에는 다시 신청할 수 있고, 처리 중으로 바뀐 신청은 철회할 수 없다.
		long second = claimId(claim(buyer, orderNo, returnClaim(itemId, 1)));
		updateClaim(second, "{\"status\":\"PROCESSING\"}").andExpect(status().isOk());
		withdraw(buyer, second).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_WITHDRAW_NOT_ALLOWED"));
		claimStatusIs(second, "PROCESSING");
	}

	@Test
	void 직접_발송은_고객이_회수_송장을_넣고_관리자는_회수_송장과_교환_상품_송장을_넣는다() throws Exception {
		long sku = insertProductWithSku("송장 상품", 10000, 10);
		String orderNo = orderAndPay(buyer, items(sku, 2), null, 0);
		deliver(orderNo);
		long itemId = orderItemIds(orderNo).get(0);

		// 방문 회수 송장은 관리자가 넣는다. 반품에는 교환 상품 송장이 없다.
		long pickup = claimId(claim(buyer, orderNo, returnClaim(itemId, 1)));
		returnInvoice(buyer, pickup).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_INVOICE_NOT_ALLOWED"));
		updateClaim(pickup, "{\"exchangeCourier\":\"CJ대한통운\"}").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_INVOICE_NOT_ALLOWED"));
		updateClaim(pickup, """
				{"returnCourier":" CJ대한통운 ","returnTrackingNumber":"111"}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("REQUESTED"))
				.andExpect(jsonPath("$.data.returnCourier").value("CJ대한통운"))
				.andExpect(jsonPath("$.data.returnTrackingNumber").value("111"));
		updateClaim(pickup, "{\"status\":\"REJECTED\"}").andExpect(status().isOk());

		// 직접 발송 교환: 고객이 회수 송장을, 관리자가 교환 상품 송장을 넣고 고객 신청 내역에 보인다.
		long direct = claimId(claim(buyer, orderNo, """
				{"type":"EXCHANGE","reason":"상품 불량","description":"다시 보내 주세요",%s,
				 "items":[{"orderItemId":%d,"quantity":1}]}
				""".formatted(RETURN_INFO.replace("PICKUP", "DIRECT"), itemId)));
		returnInvoice(other, direct).andExpect(status().isNotFound());
		returnInvoice(buyer, direct)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.returnCourier").value("우체국택배"))
				.andExpect(jsonPath("$.data.returnTrackingNumber").value("6000000000"));
		updateClaim(direct, """
				{"exchangeCourier":"CJ대한통운","exchangeTrackingNumber":"222"}
				""").andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/me/claims").with(member(buyer)))
				.andExpect(jsonPath("$.data.content[0].id").value(direct))
				.andExpect(jsonPath("$.data.content[0].returnTrackingNumber").value("6000000000"))
				.andExpect(jsonPath("$.data.content[0].exchangeCourier").value("CJ대한통운"))
				.andExpect(jsonPath("$.data.content[0].exchangeTrackingNumber").value("222"));

		// 끝난 신청의 송장은 고객이 바꿀 수 없다.
		complete(direct, "{\"buyerPaysShipping\":false}").andExpect(status().isOk());
		returnInvoice(buyer, direct).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_STATUS_CHANGE_NOT_ALLOWED"));
	}

	@Test
	void 교환은_같은_가격의_다른_옵션을_고를_수_있고_완료하면_보낼_옵션의_재고를_빼고_돌려받은_상품을_되돌린다() throws Exception {
		long small = insertProductWithSku("옵션 교환 상품", 10000, 10);
		long large = insertSku(small, "L", 10000, 1);
		long pricier = insertSku(small, "XL", 12000, 5);
		long otherProduct = insertProductWithSku("다른 상품", 10000, 5);
		String orderNo = orderAndPay(buyer, items(small, 2), null, 0);
		deliver(orderNo);
		long itemId = orderItemIds(orderNo).get(0);

		claimExpecting(orderNo, exchangeClaim(itemId, 1, pricier), 400, "CLAIM_EXCHANGE_OPTION_INVALID");
		claimExpecting(orderNo, exchangeClaim(itemId, 1, otherProduct), 400, "CLAIM_EXCHANGE_OPTION_INVALID");
		claimExpecting(orderNo, exchangeClaim(itemId, 2, large), 409, "CLAIM_EXCHANGE_OUT_OF_STOCK");
		claimExpecting(orderNo, exchangeClaim(itemId, 1, large).replace("EXCHANGE", "RETURN"), 400,
				"CLAIM_EXCHANGE_OPTION_INVALID");

		long exchange = claimId(claim(buyer, orderNo, exchangeClaim(itemId, 1, large)));
		mockMvc.perform(get("/api/v1/me/claims").with(member(buyer)))
				.andExpect(jsonPath("$.data.content[0].items[0].skuId").value(small))
				.andExpect(jsonPath("$.data.content[0].items[0].exchangeSkuId").value(large))
				.andExpect(jsonPath("$.data.content[0].items[0].exchangeOptionName").value("L"));

		// 그사이 L이 다 팔리면 완료할 수 없고 아무것도 바뀌지 않는다.
		jdbcTemplate.update("update product_sku set stock = 0 where id = ?", large);
		complete(exchange, null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_EXCHANGE_OUT_OF_STOCK"));
		claimStatusIs(exchange, "REQUESTED");
		assertThat(stockOf(small)).isEqualTo(8);

		jdbcTemplate.update("update product_sku set stock = 1 where id = ?", large);
		complete(exchange, "{\"buyerPaysShipping\":false}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("COMPLETED"))
				.andExpect(jsonPath("$.data.shippingFee").value(0))
				.andExpect(jsonPath("$.data.restock").value(true));
		assertThat(stockOf(large)).isZero();
		assertThat(stockOf(small)).isEqualTo(9);

		// 불량 교환(같은 옵션)에서 돌려받은 상품을 재고로 되돌리지 않으면 보낼 상품만 빠진다.
		long defective = claimId(claim(buyer, orderNo, exchangeClaim(itemId, 1, null)));
		complete(defective, "{\"buyerPaysShipping\":false,\"restock\":false}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.restock").value(false));
		assertThat(stockOf(small)).isEqualTo(8);
	}

	@Test
	void 관리자는_반품_환불_예정_금액을_미리_보고_완료하면_같은_금액을_돌려준다() throws Exception {
		long sku = insertProductWithSku("미리 보기 상품", 10000, 10);
		// 상품 30,000원 + 배송비 3,000원 = 33,000원
		String orderNo = orderAndPay(buyer, items(sku, 3), null, 0);
		deliver(orderNo);
		long itemId = orderItemIds(orderNo).get(0);
		long returned = claimId(claim(buyer, orderNo, returnClaim(itemId, 1)));

		refundPreview(returned, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.refundAmount").value(7000))
				.andExpect(jsonPath("$.data.refundPoints").value(0))
				.andExpect(jsonPath("$.data.returnShippingFee").value(3000))
				.andExpect(jsonPath("$.data.shippingFeeRefund").value(0))
				.andExpect(jsonPath("$.data.couponRestored").value(false))
				.andExpect(jsonPath("$.data.refundAccountRequired").value(false));
		refundPreview(returned, "false")
				.andExpect(jsonPath("$.data.refundAmount").value(10000))
				.andExpect(jsonPath("$.data.returnShippingFee").value(0));
		claimStatusIs(returned, "REQUESTED");

		when(paymentGateway.cancelPartial(eq(PAYMENT_KEY), eq(REFUND_REASON), anyString(), eq(7000L), isNull()))
				.thenReturn(pg(orderNo, PgStatus.OTHER, 33000, 26000));
		complete(returned, null)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.refundAmount").value(7000))
				.andExpect(jsonPath("$.data.shippingFee").value(3000));

		// 끝난 반품은 미리 볼 수 없다.
		refundPreview(returned, null).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLAIM_STATUS_CHANGE_NOT_ALLOWED"));
	}

	@Test
	void 취소_신청이_처리_중인_주문은_배송중으로_바꿀_수_없다() throws Exception {
		long sku = insertProductWithSku("발송 상품", 10000, 10);
		String orderNo = orderAndPay(buyer, items(sku, 1), null, 0);
		long cancel = claimId(claim(buyer, orderNo, cancelClaim("")));
		long orderId = orderId(orderNo);
		String ship = """
				{"status":"SHIPPED","courier":"CJ대한통운","trackingNumber":"1234567890"}
				""";

		patchOrder(orderId, "{\"status\":\"PREPARING\"}").andExpect(status().isOk());
		patchOrder(orderId, ship).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ORDER_CANCEL_CLAIM_PENDING"));
		assertThat(statusOf(orderNo)).isEqualTo("PREPARING");

		updateClaim(cancel, "{\"status\":\"REJECTED\",\"adminMemo\":\"이미 출고 준비 완료\"}").andExpect(status().isOk());
		patchOrder(orderId, ship).andExpect(status().isOk());
		assertThat(statusOf(orderNo)).isEqualTo("SHIPPED");
	}

	private static String items(long... skuAndQuantity) {
		StringBuilder json = new StringBuilder();
		for (int i = 0; i < skuAndQuantity.length; i += 2) {
			json.append(i == 0 ? "" : ",")
					.append("{\"skuId\":%d,\"quantity\":%d}".formatted(skuAndQuantity[i], skuAndQuantity[i + 1]));
		}
		return json.toString();
	}

	private static String returnClaim(long orderItemId, int quantity) {
		return """
				{"type":"RETURN","reason":"단순 변심","description":"마음이 바뀌었어요",%s,
				 "items":[{"orderItemId":%d,"quantity":%d}]}
				""".formatted(RETURN_INFO, orderItemId, quantity);
	}

	private static String cancelClaim(String extra) {
		return "{\"type\":\"CANCEL\",\"reason\":\"단순 변심\",\"description\":\"다른 상품으로 살게요\"" + extra + "}";
	}

	private String createOrder(long memberId, String items, Long memberCouponId, long points) throws Exception {
		String body = mockMvc.perform(post("/api/v1/orders").with(member(memberId))
						.contentType(MediaType.APPLICATION_JSON).content("""
								{"items":[%s],
								 "delivery":{"recipient":"홍길동","recipientPhone":"010-1234-5678","zipCode":"06236",
								             "address":"서울시 강남구 테헤란로 1","addressDetail":"101호","deliveryRequest":"문 앞"},
								 "memberCouponId":%s,"pointsToUse":%d}
								""".formatted(items, memberCouponId, points)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.data.orderNo");
	}

	/** 카드로 결제까지 마친 주문 */
	private String orderAndPay(long memberId, String items, Long memberCouponId, long points) throws Exception {
		String orderNo = createOrder(memberId, items, memberCouponId, points);
		long amount = totalOf(orderNo);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, amount))
				.thenReturn(pg(orderNo, PgStatus.DONE, amount, amount));
		confirm(memberId, orderNo, amount);
		return orderNo;
	}

	/** 가상계좌로 입금까지 마친 주문 */
	private String orderAndPayWithVirtualAccount(long memberId, String items) throws Exception {
		String orderNo = createOrder(memberId, items, null, 0);
		long amount = totalOf(orderNo);
		when(paymentGateway.confirm(PAYMENT_KEY, orderNo, amount))
				.thenReturn(virtualAccountPg(orderNo, PgStatus.DONE, amount, amount));
		confirm(memberId, orderNo, amount);
		return orderNo;
	}

	private void confirm(long memberId, String orderNo, long amount) throws Exception {
		mockMvc.perform(post("/api/v1/payments/confirm").with(member(memberId)).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"paymentKey":"%s","orderId":"%s","amount":%d}
								""".formatted(PAYMENT_KEY, orderNo, amount)))
				.andExpect(status().isOk());
	}

	/** 관리자가 상품 준비 → 배송중(송장) → 배송완료로 바꾼다. */
	private void deliver(String orderNo) throws Exception {
		long orderId = orderId(orderNo);
		for (String body : List.of("{\"status\":\"PREPARING\"}",
				"{\"status\":\"SHIPPED\",\"courier\":\"CJ대한통운\",\"trackingNumber\":\"1234567890\"}",
				"{\"status\":\"DELIVERED\"}")) {
			mockMvc.perform(patch("/api/v1/admin/orders/{orderId}", orderId).with(admin())
							.contentType(MediaType.APPLICATION_JSON).content(body))
					.andExpect(status().isOk());
		}
	}

	private ResultActions claim(long memberId, String orderNo, String json) throws Exception {
		return mockMvc.perform(post("/api/v1/orders/{orderNo}/claims", orderNo).with(member(memberId))
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private void claimExpecting(String orderNo, String json, int status, String code) throws Exception {
		claim(buyer, orderNo, json).andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
	}

	private long claimId(ResultActions result) throws Exception {
		String body = result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.data.id")).longValue();
	}

	private ResultActions updateClaim(long claimId, String json) throws Exception {
		return mockMvc.perform(patch("/api/v1/admin/claims/{claimId}", claimId).with(admin())
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions complete(long claimId, String json) throws Exception {
		MockHttpServletRequestBuilder request = post("/api/v1/admin/claims/{claimId}/complete", claimId).with(admin());
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return mockMvc.perform(request);
	}

	private ResultActions withdraw(long memberId, long claimId) throws Exception {
		return mockMvc.perform(post("/api/v1/me/claims/{claimId}/withdraw", claimId).with(member(memberId)));
	}

	private ResultActions returnInvoice(long memberId, long claimId) throws Exception {
		return mockMvc.perform(put("/api/v1/me/claims/{claimId}/return-invoice", claimId).with(member(memberId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"courier":"우체국택배","trackingNumber":" 6000000000 "}
						"""));
	}

	private ResultActions refundPreview(long claimId, String buyerPaysShipping) throws Exception {
		MockHttpServletRequestBuilder request = get("/api/v1/admin/claims/{claimId}/refund-preview", claimId)
				.with(admin());
		if (buyerPaysShipping != null) {
			request.param("buyerPaysShipping", buyerPaysShipping);
		}
		return mockMvc.perform(request);
	}

	private ResultActions patchOrder(long orderId, String json) throws Exception {
		return mockMvc.perform(patch("/api/v1/admin/orders/{orderId}", orderId).with(admin())
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private static String exchangeClaim(long orderItemId, int quantity, Long exchangeSkuId) {
		return """
				{"type":"EXCHANGE","reason":"사이즈 교환","description":"다른 옵션으로 바꿔 주세요",%s,
				 "items":[{"orderItemId":%d,"quantity":%d,"exchangeSkuId":%s}]}
				""".formatted(RETURN_INFO, orderItemId, quantity, exchangeSkuId);
	}

	/** 같은 상품에 옵션을 더한다. */
	private long insertSku(long sameProductSkuId, String optionName, long price, int stock) {
		Long productId = jdbcTemplate.queryForObject("select product_id from product_sku where id = ?", Long.class,
				sameProductSkuId);
		jdbcTemplate.update("""
				insert into product_sku (product_id, option_name, price, stock, version) values (?, ?, ?, ?, 0)
				""", productId, optionName, price, stock);
		return jdbcTemplate.queryForObject("select max(id) from product_sku where product_id = ?", Long.class,
				productId);
	}

	private void claimStatusIs(long claimId, String status) throws Exception {
		mockMvc.perform(get("/api/v1/admin/claims/{claimId}", claimId).with(admin()))
				.andExpect(jsonPath("$.data.status").value(status));
	}

	private long productOf(long skuId) {
		return jdbcTemplate.queryForObject("select product_id from product_sku where id = ?", Long.class, skuId);
	}

	private List<Long> orderItemIds(String orderNo) {
		return jdbcTemplate.queryForList("select id from order_item where order_id = ? order by id", Long.class,
				orderId(orderNo));
	}

	/** 받기 쿠폰(정액 할인)을 새로 만들어 회원이 받게 하고 받은 쿠폰 ID를 돌려준다. */
	private long downloadNewCoupon(long memberId, long discount) throws Exception {
		return downloadNewCoupon(memberId, discount, "");
	}

	/** extra는 쿠폰 종류·대상 같은 JSON 필드(#283) */
	private long downloadNewCoupon(long memberId, long discount, String extra) throws Exception {
		LocalDate today = LocalDate.now();
		String coupon = mockMvc.perform(post("/api/v1/admin/coupons").with(admin())
						.contentType(MediaType.APPLICATION_JSON).content("""
								{"name":"반품 쿠폰","code":"R%s","benefitType":"AMOUNT","benefitValue":%d,
								 "maxDiscountAmount":null,"minimumOrderAmount":0,"issueMethod":"DOWNLOAD","issueLimit":null,
								 "validityMode":"PERIOD","startsAt":"%s","endsAt":"%s","paused":false,"notice":"안내"%s}
								""".formatted(UUID.randomUUID().toString().substring(0, 8), discount, today,
								today.plusDays(5), extra)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		long couponId = ((Number) JsonPath.read(coupon, "$.data.id")).longValue();
		String memberCoupon = mockMvc.perform(post("/api/v1/me/coupons/{couponId}/download", couponId)
						.with(member(memberId)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(memberCoupon, "$.data.id")).longValue();
	}

	private void myCouponStatusIs(long memberCouponId, String status) throws Exception {
		mockMvc.perform(get("/api/v1/me/coupons").with(member(buyer)))
				.andExpect(jsonPath("$.data[?(@.id == " + memberCouponId + ")].status").value(status));
	}

	private void adjustPoints(long memberId, long amount) throws Exception {
		mockMvc.perform(post("/api/v1/admin/points").with(admin()).header("Idempotency-Key", java.util.UUID.randomUUID())
				.contentType(MediaType.APPLICATION_JSON)
						.content("{\"memberId\":%d,\"amount\":%d,\"reason\":\"보상\"}".formatted(memberId, amount)))
				.andExpect(status().isCreated());
	}

	private void pointBalanceIs(long balance) throws Exception {
		mockMvc.perform(get("/api/v1/me/points").with(member(buyer)))
				.andExpect(jsonPath("$.data.balance").value(balance));
	}

	private PgPayment pg(String orderNo, PgStatus status, long amount, long balance) {
		return new PgPayment(PAYMENT_KEY, orderNo, status, amount, balance, "카드", LocalDateTime.now());
	}

	private PgPayment virtualAccountPg(String orderNo, PgStatus status, long amount, long balance) {
		return new PgPayment(PAYMENT_KEY, orderNo, status, amount, balance, "가상계좌", LocalDateTime.now(),
				new PgVirtualAccount("004", "12345678", "홍길동", LocalDateTime.now().plusDays(1)), "webhook-secret");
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

	private long salesCountOf(long skuId) {
		entityManager.flush();
		return jdbcTemplate.queryForObject("""
				select p.sales_count from product p join product_sku s on s.product_id = p.id where s.id = ?
				""", Long.class, skuId);
	}

	private long totalOf(String orderNo) {
		return jdbcTemplate.queryForObject("select total_amount from orders where order_no = ?", Long.class, orderNo);
	}

	private String statusOf(String orderNo) {
		entityManager.flush();
		return jdbcTemplate.queryForObject("select status from orders where order_no = ?", String.class, orderNo);
	}

	private long orderId(String orderNo) {
		return jdbcTemplate.queryForObject("select id from orders where order_no = ?", Long.class, orderNo);
	}

	/** 테스트 트랜잭션 안에서 저장·삭제한 환불 계좌를 DB에 반영한 뒤 센다. */
	private long refundAccountRows() {
		entityManager.flush();
		return jdbcTemplate.queryForObject("select count(*) from order_refund_account", Long.class);
	}
}
