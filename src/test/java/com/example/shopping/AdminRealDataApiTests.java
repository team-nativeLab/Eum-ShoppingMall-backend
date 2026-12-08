package com.example.shopping;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;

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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

/** 관리자·고객 화면을 실제 서버에 붙일 때 필요한 값: 공지 예약 게시, 탈퇴 회원 목록, 상품 목록 재고, 주문 취소 가능 여부(#231) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AdminRealDataApiTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void 예약한_공지는_게시_시각_전에는_고객에게_보이지_않고_관리자는_게시_상태별로_본다() throws Exception {
		long adminId = insertMember("notice-admin@example.com", "관리자");
		String tomorrow = OffsetDateTime.now().plusDays(1).truncatedTo(ChronoUnit.SECONDS).toString();
		int scheduledId = idOf(postJson("/api/v1/admin/notices", admin(adminId), """
				{"title":"설 연휴 배송 안내","content":"연휴 동안 배송을 쉽니다.","publishedAt":"%s"}
				""".formatted(tomorrow))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.status").value("SCHEDULED"))
				.andExpect(jsonPath("$.data.publishedAt").isNotEmpty()));
		int publishedId = idOf(postJson("/api/v1/admin/notices", admin(adminId), """
				{"title":"정상 영업 안내","content":"본문"}
				""")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.status").value("PUBLISHED"))
				.andExpect(jsonPath("$.data.publishedAt").doesNotExist()));

		// 고객: 예약 시각 전의 공지는 목록과 상세에 없다. 게시일(publishedAt)은 예약하지 않았으면 등록 시각이다.
		mockMvc.perform(get("/api/v1/notices"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.content[*].id").value(hasItem(publishedId)))
				.andExpect(jsonPath("$.data.content[*].id").value(not(hasItem(scheduledId))))
				.andExpect(jsonPath("$.data.content[*].publishedAt").value(everyItem(org.hamcrest.Matchers.notNullValue())));
		mockMvc.perform(get("/api/v1/notices/{noticeId}", scheduledId)).andExpect(status().isNotFound());

		// 관리자: 게시 상태별 목록
		mockMvc.perform(get("/api/v1/admin/notices").param("status", "SCHEDULED").with(admin(adminId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.content[*].id").value(hasItem(scheduledId)))
				.andExpect(jsonPath("$.data.content[*].status").value(everyItem(is("SCHEDULED"))));
		mockMvc.perform(get("/api/v1/admin/notices").param("status", "PUBLISHED").with(admin(adminId)))
				.andExpect(jsonPath("$.data.content[*].id").value(hasItem(publishedId)))
				.andExpect(jsonPath("$.data.content[*].id").value(not(hasItem(scheduledId))));
		mockMvc.perform(get("/api/v1/admin/notices").with(admin(adminId)))
				.andExpect(jsonPath("$.data.content[*].id").value(hasItem(scheduledId)))
				.andExpect(jsonPath("$.data.content[*].id").value(hasItem(publishedId)));

		// 예약을 풀고 바로 게시하려면 지난 시각을 보낸다.
		String aMinuteAgo = OffsetDateTime.now().minusMinutes(1).truncatedTo(ChronoUnit.SECONDS).toString();
		patchJson("/api/v1/admin/notices/" + scheduledId, admin(adminId), "{\"publishedAt\":\"%s\"}".formatted(aMinuteAgo))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PUBLISHED"));
		mockMvc.perform(get("/api/v1/notices/{noticeId}", scheduledId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.publishedAt").isNotEmpty());

		// 숨기면 숨김 목록으로 간다.
		patchJson("/api/v1/admin/notices/" + publishedId, admin(adminId), "{\"visible\":false}")
				.andExpect(jsonPath("$.data.status").value("HIDDEN"));
		mockMvc.perform(get("/api/v1/admin/notices").param("status", "HIDDEN").with(admin(adminId)))
				.andExpect(jsonPath("$.data.content[*].id").value(hasItem(publishedId)))
				.andExpect(jsonPath("$.data.content[*].status").value(everyItem(is("HIDDEN"))));
		mockMvc.perform(get("/api/v1/admin/notices").param("status", "NOPE").with(admin(adminId)))
				.andExpect(status().isBadRequest());
	}

	@Test
	void 관리자는_탈퇴_회원만_따로_조회하고_탈퇴_시각을_본다() throws Exception {
		long adminId = insertMember("member-admin@example.com", "관리자");
		long activeId = insertMember("active-member@example.com", "정상 회원");
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, withdrawn_at, created_at, updated_at)
				values ('withdrawn-member@example.invalid', 'x', '탈퇴한 회원', 'USER', 'WITHDRAWN', now(), now(), now())
				""");
		long withdrawnId = jdbcTemplate.queryForObject(
				"select id from member where email = 'withdrawn-member@example.invalid'", Long.class);

		mockMvc.perform(get("/api/v1/admin/users").param("status", "WITHDRAWN").with(admin(adminId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.content[*].id").value(hasItem(Math.toIntExact(withdrawnId))))
				.andExpect(jsonPath("$.data.content[*].id").value(not(hasItem(Math.toIntExact(activeId)))))
				.andExpect(jsonPath("$.data.content[*].status").value(everyItem(is("WITHDRAWN"))))
				.andExpect(jsonPath("$.data.content[*].withdrawnAt").value(everyItem(org.hamcrest.Matchers.notNullValue())));
		// 상태와 검색어를 함께 쓸 수 있다.
		mockMvc.perform(get("/api/v1/admin/users").param("status", "ACTIVE").param("keyword", "active-member")
				.with(admin(adminId)))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].id").value(Math.toIntExact(activeId)));
		mockMvc.perform(get("/api/v1/admin/users").param("status", "NOPE").with(admin(adminId)))
				.andExpect(status().isBadRequest());
	}

	@Test
	void 관리자_상품_목록에_판매_중인_옵션의_수와_재고_합계가_있다() throws Exception {
		long adminId = insertMember("product-admin@example.com", "관리자");
		jdbcTemplate.update("""
				insert into product (name, brand, base_price, price_visible, featured, status, created_at, updated_at)
				values ('재고확인 안전모', '세이프가드', 10000, true, false, 'ON_SALE', now(), now())
				""");
		long productId = jdbcTemplate.queryForObject("select id from product where name = '재고확인 안전모'", Long.class);
		jdbcTemplate.update("""
				insert into product_sku (product_id, option_name, price, stock, version, is_active) values
				(?, 'S', 10000, 3, 0, true), (?, 'M', 10000, 4, 0, true), (?, 'L', 10000, 100, 0, false)
				""", productId, productId, productId);

		mockMvc.perform(get("/api/v1/admin/products").param("keyword", "재고확인").with(admin(adminId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				// 삭제(판매 중지)한 옵션 L은 세지 않는다.
				.andExpect(jsonPath("$.data.content[0].skuCount").value(2))
				.andExpect(jsonPath("$.data.content[0].totalStock").value(7));
	}

	@Test
	void 주문의_취소_가능_여부는_서버의_취소_규칙과_같다() throws Exception {
		long adminId = insertMember("order-admin@example.com", "관리자");
		long buyerId = insertMember("order-buyer@example.com", "구매자");
		insertOrder("CANCEL-PAID", buyerId, "PAID", LocalDateTime.now());
		insertOrder("CANCEL-PREPARING", buyerId, "PREPARING", LocalDateTime.now());
		insertOrder("CANCEL-PENDING", buyerId, "PENDING", null);
		insertOrder("CANCEL-WAITING-DEPOSIT", buyerId, "WAITING_DEPOSIT", null);
		insertOrder("CANCEL-SHIPPED", buyerId, "SHIPPED", LocalDateTime.now());

		// 고객은 결제 완료·상품 준비중일 때만 취소할 수 있다.
		expectCustomerCancellable("CANCEL-PAID", buyerId, true);
		expectCustomerCancellable("CANCEL-PREPARING", buyerId, true);
		expectCustomerCancellable("CANCEL-PENDING", buyerId, false);
		expectCustomerCancellable("CANCEL-SHIPPED", buyerId, false);

		// 관리자는 WAITING_DEPOSIT·PAID·PREPARING만 취소할 수 있고, PENDING·배송 시작 주문은 취소할 수 없다.
		expectAdminCancellable("CANCEL-PENDING", adminId, false);
		expectAdminCancellable("CANCEL-WAITING-DEPOSIT", adminId, true);
		expectAdminCancellable("CANCEL-PAID", adminId, true);
		expectAdminCancellable("CANCEL-PREPARING", adminId, true);
		expectAdminCancellable("CANCEL-SHIPPED", adminId, false);
		long shippedId = jdbcTemplate.queryForObject("select id from orders where order_no = 'CANCEL-SHIPPED'", Long.class);
		mockMvc.perform(get("/api/v1/admin/orders/{orderId}", shippedId).with(admin(adminId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.cancellable").value(false));
	}

	private void expectCustomerCancellable(String orderNo, long buyerId, boolean cancellable) throws Exception {
		mockMvc.perform(get("/api/v1/orders/{orderNo}", orderNo).with(member(buyerId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.cancellable").value(cancellable));
	}

	private void expectAdminCancellable(String orderNo, long adminId, boolean cancellable) throws Exception {
		mockMvc.perform(get("/api/v1/admin/orders").param("orderNo", orderNo).with(admin(adminId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].cancellable").value(cancellable));
	}

	private ResultActions postJson(String path, RequestPostProcessor user, String body) throws Exception {
		return mockMvc.perform(post(path).with(user).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions patchJson(String path, RequestPostProcessor user, String body) throws Exception {
		return mockMvc.perform(patch(path).with(user).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private long insertMember(String email, String name) {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, phone, role, status, created_at, updated_at)
				values (?, 'x', ?, '01012345678', 'USER', 'ACTIVE', now(), now())
				""", email, name);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private void insertOrder(String orderNo, long memberId, String status, LocalDateTime paidAt) {
		jdbcTemplate.update("""
				insert into orders (order_no, member_id, status, total_amount, item_amount, discount_amount,
				                    shipping_fee, order_name, recipient, expires_at, paid_at, version,
				                    created_at, updated_at)
				values (?, ?, ?, 50000, 50000, 0, 0, '산업용 안전모', '홍길동', now(), ?, 0, now(), now())
				""", orderNo, memberId, status, paidAt);
	}

	private static int idOf(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.data.id");
	}

	private static RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}

	private static RequestPostProcessor admin(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}
}
