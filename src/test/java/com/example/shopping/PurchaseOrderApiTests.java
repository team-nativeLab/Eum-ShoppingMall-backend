package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

/** 관리자 발주 관리(1-1): 발주처별 수집 묶음, 라인 필드, 발주 전송 표시의 멱등성, 권한 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PurchaseOrderApiTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private long adminId;
	private long buyerId;
	private long closedSupplier;
	private long autoSupplier;
	private long freshSupplier;
	private long emptySupplier;

	@BeforeEach
	void setUp() {
		adminId = insertMember("po-admin@example.com", "ADMIN");
		buyerId = insertMember("po-buyer@example.com", "USER");
		// 등록 순서대로 ID가 커진다. 목록은 최근 등록 순(ID 역순)이다.
		closedSupplier = insertSupplier("마감발주처", 2);
		autoSupplier = insertSupplier("자동발주처", 2);
		freshSupplier = insertSupplier("새발주처", 14);
		emptySupplier = insertSupplier("빈발주처", 3);
	}

	@Test
	@SuppressWarnings("unchecked")
	void 발주처별로_묶고_수집_창_상태와_라인_필드를_준다() throws Exception {
		LocalDateTime threeDaysAgo = LocalDateTime.now().minusDays(3);
		long closedSku = insertSku(insertProduct("마감 상품", closedSupplier), "L");
		long autoSku = insertSku(insertProduct("자동 상품", autoSupplier), "M");
		long freshSku = insertSku(insertProduct("새 상품", freshSupplier), "기본");
		long noSupplierSku = insertSku(insertProduct("발주처 없는 상품", null), "기본");

		long closedOrder = insertOrder("PO-1", "PAID", threeDaysAgo);
		insertItem(closedOrder, closedSku, "CANCELED", 1);
		insertItem(closedOrder, closedSku, "ORDERED", 2);
		insertItem(insertOrder("PO-2", "PREPARING", threeDaysAgo), autoSku, "ORDERED", 1);
		insertItem(insertOrder("PO-3", "PAID", LocalDateTime.now().minusHours(1)), freshSku, "ORDERED", 3);
		insertItem(insertOrder("PO-4", "SHIPPED", threeDaysAgo), freshSku, "ORDERED", 1);
		insertItem(insertOrder("PO-5", "DELIVERED", threeDaysAgo), freshSku, "ORDERED", 1);
		insertItem(insertOrder("PO-6", "PAID", threeDaysAgo), noSupplierSku, "ORDERED", 1);
		// 결제 전·취소 처리 중·취소 주문은 들어오지 않는다.
		insertItem(insertOrder("PO-7", "PENDING", threeDaysAgo), freshSku, "ORDERED", 1);
		insertItem(insertOrder("PO-8", "CANCEL_REQUESTED", threeDaysAgo), freshSku, "ORDERED", 1);
		insertItem(insertOrder("PO-9", "CANCELED", threeDaysAgo), freshSku, "ORDERED", 1);

		String body = mockMvc.perform(get("/api/v1/admin/purchase-orders").with(admin()))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		List<Map<String, Object>> groups = JsonPath.read(body, "$.data");
		// 발주처 목록 순서(최근 등록 순) 다음에 미지정 묶음
		assertThat(groups).extracting(group -> group.get("supplierName"))
				.containsExactly("빈발주처", "새발주처", "자동발주처", "마감발주처", "발주처 미지정");

		Map<String, Object> empty = groups.get(0);
		assertThat(empty).containsEntry("supplierId", (int) emptySupplier).containsEntry("orderDeadlineDays", 3)
				.containsEntry("autoOrderEnabled", true).containsEntry("windowState", "empty")
				.containsEntry("windowStartedAt", null).containsEntry("windowClosesAt", null);
		assertThat((List<Object>) empty.get("lines")).isEmpty();

		// 새 발주처: 수집 대상은 1시간 전 주문 하나라 14일 기한 안(waiting). 배송중·배송완료 라인도 단계와 함께 보인다.
		Map<String, Object> fresh = groups.get(1);
		assertThat(fresh).containsEntry("windowState", "waiting");
		List<Map<String, Object>> freshLines = (List<Map<String, Object>>) fresh.get("lines");
		assertThat(freshLines).extracting(line -> line.get("orderNumber") + ":" + line.get("orderStatus") + ":"
				+ line.get("purchaseStage")).containsExactly("PO-4:shipping:shipping", "PO-5:delivered:delivered",
						"PO-3:paid:waiting");
		Map<String, Object> waiting = freshLines.get(2);
		assertThat(waiting).containsKeys("orderId", "lineIndex", "orderNumber", "orderedAt", "productName", "quantity",
				"orderStatus", "sentAt", "purchaseStage");
		assertThat(waiting).containsEntry("lineIndex", 0).containsEntry("productName", "새 상품")
				.containsEntry("optionName", "기본").containsEntry("quantity", 3).containsEntry("sentAt", null);
		assertThat(waiting.get("orderedAt").toString()).endsWith("+09:00");
		assertThat(fresh.get("windowStartedAt")).isEqualTo(waiting.get("orderedAt"));

		// 3일 전 주문 + 기한 2일: 마감이 지났으면 모두 auto_target이다(#314).
		assertThat(groups.get(2)).containsEntry("windowState", "auto_target").containsEntry("autoOrderEnabled", true);
		Map<String, Object> closed = groups.get(3);
		assertThat(closed).containsEntry("windowState", "auto_target").containsEntry("autoOrderEnabled", true);
		List<Map<String, Object>> closedLines = (List<Map<String, Object>>) closed.get("lines");
		// 취소한 품목은 빠지지만 라인 번호는 차지한다(주문 상세의 품목 순서와 같다).
		assertThat(closedLines).hasSize(1);
		assertThat(closedLines.get(0)).containsEntry("lineIndex", 1).containsEntry("quantity", 2);
		String startedAt = closed.get("windowStartedAt").toString();
		String closesAt = closed.get("windowClosesAt").toString();
		assertThat(java.time.OffsetDateTime.parse(closesAt))
				.isEqualTo(java.time.OffsetDateTime.parse(startedAt).plusHours(48));

		Map<String, Object> unassigned = groups.get(4);
		assertThat(unassigned).containsEntry("supplierId", null).containsEntry("orderDeadlineDays", null)
				.containsEntry("windowClosesAt", null).containsEntry("windowState", "waiting")
				.containsEntry("autoOrderEnabled", false);
		assertThat((List<Object>) unassigned.get("lines")).hasSize(1);
	}

	@Test
	void 조회_조건을_모두_만족하는_라인만_주고_수집_창은_전체_라인으로_계산한다() throws Exception {
		long freshSku = insertSku(insertProduct("Safety 장갑", freshSupplier), "블랙 / L");
		long closedSku = insertSku(insertProduct("안전화", closedSupplier), "270");
		LocalDateTime first = LocalDateTime.of(2026, 12, 1, 0, 0);
		insertItem(insertOrder("FL-1", "PAID", first), freshSku, "ORDERED", 1);
		insertItem(insertOrder("FL-2", "PREPARING", first.plusDays(1).minusSeconds(1)), freshSku, "ORDERED", 1);
		insertItem(insertOrder("FL-3", "SHIPPED", first.plusDays(1)), freshSku, "ORDERED", 1);
		insertItem(insertOrder("FL-4", "PAID", first.plusDays(2)), closedSku, "ORDERED", 1);

		// 양 끝 날짜를 포함한다(한국 시간 12월 1일 하루).
		assertThat(orderNumbers("orderedFrom", "2026-12-01", "orderedTo", "2026-12-01")).containsExactly("FL-1", "FL-2");
		assertThat(orderNumbers("orderedFrom", "2026-12-02")).containsExactlyInAnyOrder("FL-3", "FL-4");
		assertThat(orderNumbers("purchaseStage", "shipping")).containsExactly("FL-3");
		assertThat(orderNumbers("orderStatus", "preparing")).containsExactly("FL-2");
		// 검색어는 주문번호·상품명·옵션명에서 대소문자 구분 없이 찾는다.
		assertThat(orderNumbers("keyword", " safety ")).containsExactly("FL-1", "FL-2", "FL-3");
		assertThat(orderNumbers("keyword", "270")).containsExactly("FL-4");
		assertThat(orderNumbers("keyword", "fl-2")).containsExactly("FL-2");
		assertThat(orderNumbers("keyword", "%")).isEmpty();
		// 조건은 모두 맞아야 한다.
		assertThat(orderNumbers("keyword", "safety", "orderStatus", "paid", "supplierId", "" + freshSupplier))
				.containsExactly("FL-1");
		assertThat(orderNumbers("keyword", "safety", "supplierId", "" + closedSupplier)).isEmpty();

		// 라인 조건이 있으면 맞는 라인이 없는 묶음은 빠지고, 수집 창은 걸러진 라인까지 세어 계산한다.
		String filtered = list("orderStatus", "preparing");
		assertThat(JsonPath.<List<String>>read(filtered, "$.data[*].supplierName")).containsExactly("새발주처");
		assertThat(JsonPath.<String>read(filtered, "$.data[0].windowStartedAt")).startsWith("2026-12-01T00:00");
		// 발주처만 고르면 라인이 없어도 그 발주처 묶음을 준다. 없는 발주처면 빈 목록이다.
		assertThat(JsonPath.<List<String>>read(list("supplierId", "" + emptySupplier), "$.data[*].supplierName"))
				.containsExactly("빈발주처");
		assertThat(JsonPath.<List<Object>>read(list("supplierId", "999999"), "$.data")).isEmpty();
		// 빈 값은 조건이 없는 것과 같다.
		assertThat(JsonPath.<List<Object>>read(list("keyword", " ", "purchaseStage", ""), "$.data"))
				.isEqualTo(JsonPath.<List<Object>>read(list(), "$.data")).hasSize(4);
	}

	@Test
	void 조회_조건의_값이_틀리면_400이다() throws Exception {
		for (String[] wrong : new String[][] { { "purchaseStage", "done" }, { "purchaseStage", "WAITING" },
				{ "orderStatus", "pending" }, { "orderedFrom", "2026-13-01" }, { "orderedTo", "20261201" },
				{ "orderedTo", "+999999999-12-31" }, { "supplierId", "abc" } }) {
			mockMvc.perform(get("/api/v1/admin/purchase-orders").with(admin()).param(wrong[0], wrong[1]))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		}
	}

	@Test
	void 발주_전송은_수집_대상만_기록하고_이미_보낸_라인은_다시_보내지_않고_skipped로_준다() throws Exception {
		LocalDateTime yesterday = LocalDateTime.now().minusDays(1);
		long freshSku = insertSku(insertProduct("새 상품", freshSupplier), "기본");
		long otherSku = insertSku(insertProduct("다른 발주처 상품", closedSupplier), "기본");
		long noSupplierSku = insertSku(insertProduct("발주처 없는 상품", null), "기본");
		long waitingOrder = insertOrder("MS-1", "PAID", yesterday);
		insertItem(waitingOrder, freshSku, "ORDERED", 1);
		long shippedOrder = insertOrder("MS-2", "SHIPPED", yesterday);
		insertItem(shippedOrder, freshSku, "ORDERED", 1);
		long otherOrder = insertOrder("MS-3", "PREPARING", yesterday);
		insertItem(otherOrder, otherSku, "ORDERED", 1);
		long unassignedOrder = insertOrder("MS-4", "PAID", yesterday);
		insertItem(unassignedOrder, noSupplierSku, "ORDERED", 1);
		String request = """
				{"supplierId":%d,"lineKeys":[
				  {"orderId":%d,"lineIndex":0},{"orderId":%d,"lineIndex":0},{"orderId":%d,"lineIndex":0},
				  {"orderId":%d,"lineIndex":0},{"orderId":%d,"lineIndex":0},{"orderId":%d,"lineIndex":5}]}
				""".formatted(freshSupplier, waitingOrder, waitingOrder, shippedOrder, otherOrder, unassignedOrder,
				waitingOrder);

		markSent(request)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.updated").value(1))
				.andExpect(jsonPath("$.data.skipped").value(5))
				.andExpect(jsonPath("$.data.sentAt").exists())
				.andExpect(jsonPath("$.data.updatedLines[0].orderId").value(waitingOrder))
				.andExpect(jsonPath("$.data.skippedLines[0].reason").value("ALREADY_SENT"))
				.andExpect(jsonPath("$.data.skippedLines[1].reason").value("NOT_WAITING"))
				.andExpect(jsonPath("$.data.skippedLines[2].reason").value("SUPPLIER_MISMATCH"))
				.andExpect(jsonPath("$.data.skippedLines[3].reason").value("SUPPLIER_UNASSIGNED"))
				.andExpect(jsonPath("$.data.skippedLines[4].reason").value("NOT_FOUND"));
		LocalDateTime firstSentAt = sentAt(waitingOrder);
		assertThat(firstSentAt).isNotNull();

		// 같은 요청을 다시 보내도 이미 보낸 라인은 skipped(ALREADY_SENT)이고 전송 시각은 그대로다.
		markSent(request)
				.andExpect(jsonPath("$.data.updated").value(0))
				.andExpect(jsonPath("$.data.skipped").value(6))
				.andExpect(jsonPath("$.data.sentAt").doesNotExist())
				.andExpect(jsonPath("$.data.skippedLines[0].orderId").value(waitingOrder))
				.andExpect(jsonPath("$.data.skippedLines[0].reason").value("ALREADY_SENT"));
		assertThat(sentAt(waitingOrder)).isEqualTo(firstSentAt);

		// 목록에서는 보낸 라인이 sent가 되고, 수집 대상이 없어진 묶음은 empty다.
		String body = mockMvc.perform(get("/api/v1/admin/purchase-orders").with(admin()))
				.andReturn().getResponse().getContentAsString();
		List<Map<String, Object>> fresh = JsonPath.read(body,
				"$.data[?(@.supplierName == '새발주처')].lines[?(@.orderNumber == 'MS-1')]");
		assertThat(fresh).singleElement().satisfies(line -> {
			assertThat(line).containsEntry("purchaseStage", "sent");
			assertThat(line.get("sentAt")).isNotNull();
		});
		List<String> states = JsonPath.read(body, "$.data[?(@.supplierName == '새발주처')].windowState");
		assertThat(states).containsExactly("empty");
	}

	@Test
	void 발주처를_고르지_않으면_발주처가_있는_수집_대상을_모두_기록하고_없는_발주처는_404다() throws Exception {
		long sku = insertSku(insertProduct("새 상품", freshSupplier), "기본");
		long order = insertOrder("MS-5", "PREPARING", LocalDateTime.now());
		insertItem(order, sku, "ORDERED", 1);
		markSent("{\"lineKeys\":[{\"orderId\":%d,\"lineIndex\":0}]}".formatted(order))
				.andExpect(jsonPath("$.data.updated").value(1));
		markSent("{\"supplierId\":999999,\"lineKeys\":[{\"orderId\":%d,\"lineIndex\":0}]}".formatted(order))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SUPPLIER_NOT_FOUND"));
		markSent("{\"lineKeys\":[]}").andExpect(status().isBadRequest());
		markSent("{\"lineKeys\":[{\"orderId\":%d,\"lineIndex\":-1}]}".formatted(order))
				.andExpect(status().isBadRequest());
	}

	@Test
	void 관리자만_부를_수_있다() throws Exception {
		RequestPostProcessor customer = jwt().jwt(token -> token.subject(String.valueOf(buyerId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
		mockMvc.perform(get("/api/v1/admin/purchase-orders").with(customer)).andExpect(status().isForbidden());
		mockMvc.perform(post("/api/v1/admin/purchase-orders/mark-sent").with(customer)
						.contentType(MediaType.APPLICATION_JSON).content("{\"lineKeys\":[{\"orderId\":1,\"lineIndex\":0}]}"))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/admin/purchase-orders").with(anonymous())).andExpect(status().isUnauthorized());
	}

	@Test
	void 발주처의_마감_기한은_보낸_때만_바뀌고_자동_발주는_늘_켜져_있다() throws Exception {
		String base = """
				"companyName":"설정발주처","contactName":"김담당","contactPhone":"02-1234-5678",
				"contactEmail":"po@example.com","orderChannel":"EMAIL","orderEmail":"order@example.com"
				""";
		String created = mockMvc.perform(post("/api/v1/admin/suppliers").with(admin())
						.contentType(MediaType.APPLICATION_JSON).content("{" + base + "}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.orderDeadlineDays").value(2))
				.andExpect(jsonPath("$.data.autoOrderEnabled").value(true))
				.andReturn().getResponse().getContentAsString();
		long id = ((Number) JsonPath.read(created, "$.data.id")).longValue();
		mockMvc.perform(put("/api/v1/admin/suppliers/{id}", id).with(admin())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{" + base + ",\"orderDeadlineDays\":5,\"autoOrderEnabled\":false}"))
				.andExpect(jsonPath("$.data.orderDeadlineDays").value(5))
				.andExpect(jsonPath("$.data.autoOrderEnabled").value(true));
		// 이 값을 모르는 화면이 저장해도 설정은 그대로다.
		mockMvc.perform(put("/api/v1/admin/suppliers/{id}", id).with(admin())
						.contentType(MediaType.APPLICATION_JSON).content("{" + base + "}"))
				.andExpect(jsonPath("$.data.orderDeadlineDays").value(5))
				.andExpect(jsonPath("$.data.autoOrderEnabled").value(true));
		for (int days : new int[] { 0, 15 }) {
			mockMvc.perform(put("/api/v1/admin/suppliers/{id}", id).with(admin())
							.contentType(MediaType.APPLICATION_JSON).content("{" + base + ",\"orderDeadlineDays\":" + days + "}"))
					.andExpect(status().isBadRequest());
		}
	}

	private List<String> orderNumbers(String... params) throws Exception {
		return JsonPath.read(list(params), "$.data[*].lines[*].orderNumber");
	}

	/** @param params 이름과 값을 번갈아 */
	private String list(String... params) throws Exception {
		MockHttpServletRequestBuilder request = get("/api/v1/admin/purchase-orders").with(admin());
		for (int i = 0; i < params.length; i += 2) {
			request.param(params[i], params[i + 1]);
		}
		return mockMvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
	}

	private ResultActions markSent(String body) throws Exception {
		return mockMvc.perform(post("/api/v1/admin/purchase-orders/mark-sent").with(admin())
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private RequestPostProcessor admin() {
		return jwt().jwt(token -> token.subject(String.valueOf(adminId)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}

	private LocalDateTime sentAt(long orderId) {
		return jdbcTemplate.queryForObject("select purchase_sent_at from order_item where order_id = ?",
				LocalDateTime.class, orderId);
	}

	private long insertMember(String email, String role) {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values (?, 'hash', '발주 테스트', ?, 'ACTIVE', now(), now())
				""", email, role);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private long insertSupplier(String name, int deadlineDays) {
		jdbcTemplate.update("""
				insert into supplier (company_name, contact_name, contact_phone, contact_email, order_channel, order_email,
				                      address, memo, order_deadline_days, auto_order_enabled, created_at, updated_at)
				values (?, '담당자', '02-0000-0000', 'supplier@example.com', 'EMAIL', 'order@example.com', '', '', ?, true,
				        now(), now())
				""", name, deadlineDays);
		return jdbcTemplate.queryForObject("select id from supplier where company_name = ?", Long.class, name);
	}

	private long insertProduct(String name, Long supplierId) {
		jdbcTemplate.update("""
				insert into product (name, base_price, price_visible, status, supplier_id, created_at, updated_at)
				values (?, 10000, true, 'ON_SALE', ?, now(), now())
				""", name, supplierId);
		return jdbcTemplate.queryForObject("select id from product where name = ?", Long.class, name);
	}

	private long insertSku(long productId, String optionName) {
		jdbcTemplate.update("insert into product_sku (product_id, option_name, price, stock, version) values (?, ?, 10000, 10, 0)",
				productId, optionName);
		return jdbcTemplate.queryForObject("select id from product_sku where product_id = ? and option_name = ?",
				Long.class, productId, optionName);
	}

	private long insertOrder(String orderNo, String status, LocalDateTime createdAt) {
		jdbcTemplate.update("""
				insert into orders (order_no, member_id, status, total_amount, item_amount, discount_amount,
				                    shipping_fee, order_name, recipient, expires_at, version, created_at, updated_at)
				values (?, ?, ?, 10000, 10000, 0, 0, '안전용품', '홍길동', now(), 0, ?, ?)
				""", orderNo, buyerId, status, createdAt, createdAt);
		return jdbcTemplate.queryForObject("select id from orders where order_no = ?", Long.class, orderNo);
	}

	private void insertItem(long orderId, long skuId, String status, int quantity) {
		jdbcTemplate.update("""
				insert into order_item (order_id, sku_id, product_name, option_name, order_price, quantity, status)
				select ?, s.id, p.name, s.option_name, 10000, ?, ? from product_sku s join product p on p.id = s.product_id
				where s.id = ?
				""", orderId, quantity, status, skuId);
	}
}
