package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

import jakarta.persistence.EntityManager;

/** 화면에 있는데 서버에 없던 회원·문의·리뷰 API(#234): 탈퇴 사유·탈퇴 전 확인, 이메일 찾기, 내 문의 상세, 리뷰 수정·삭제, 상품 문의 삭제 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class MemberApiGapsTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	@Test
	void 탈퇴_전_확인으로_막는_주문을_알려_주고_탈퇴하면_사유를_관리자가_본다() throws Exception {
		send(post("/api/v1/auth/signup"), null, """
				{"email":"leave@example.com","password":"test-pass-1234","name":"홍길동",
				 "termsAgreed":true,"privacyAgreed":true}
				""").andExpect(status().isCreated());
		long memberId = jdbcTemplate.queryForObject("select id from member where email = 'leave@example.com'",
				Long.class);
		long adminId = insertMember("leave-admin@example.com", "관리자", null);
		long orderId = insertOrder("LEAVE-0001", memberId, "SHIPPED");

		mockMvc.perform(get("/api/v1/me/withdrawal-check").with(member(memberId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.withdrawable").value(false))
				.andExpect(jsonPath("$.data.activeOrderCount").value(1))
				.andExpect(jsonPath("$.data.passwordRequired").value(true));
		String body = """
				{"password":"test-pass-1234","reason":"기타","reasonDetail":"이직해서 더 쓰지 않습니다."}
				""";
		send(delete("/api/v1/me"), member(memberId), body)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ACCOUNT_HAS_ACTIVE_ORDERS"));

		jdbcTemplate.update("update orders set status = 'DELIVERED' where id = ?", orderId);
		entityManager.clear();
		mockMvc.perform(get("/api/v1/me/withdrawal-check").with(member(memberId)))
				.andExpect(jsonPath("$.data.withdrawable").value(true))
				.andExpect(jsonPath("$.data.activeOrderCount").value(0));
		send(delete("/api/v1/me"), member(memberId), body).andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/admin/users/{userId}", memberId).with(admin(adminId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("WITHDRAWN"))
				.andExpect(jsonPath("$.data.withdrawalReason").value("기타"))
				.andExpect(jsonPath("$.data.withdrawalReasonDetail").value("이직해서 더 쓰지 않습니다."));
	}

	@Test
	void 이메일_찾기는_맞는_회원의_휴대폰으로만_알림을_남기고_응답은_늘_같다() throws Exception {
		insertMember("found-me@example.com", "김이음", "01055556666");
		insertMember("found-admin@example.com", "김이음", "01077778888");
		jdbcTemplate.update("update member set role = 'ADMIN' where email = 'found-admin@example.com'");

		// 맞는 회원이 있든 없든 응답은 같다.
		findEmail("김이음", "010-5555-6666").andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
		findEmail("김이음", "010-0000-0000").andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
		// 관리자 계정은 찾지 않는다.
		findEmail("김이음", "010-7777-8888").andExpect(status().isOk());
		findEmail("김이음", "abc").andExpect(status().isBadRequest());

		assertThat(jdbcTemplate.queryForList("""
				select recipient from notification_message where reference_type = 'FIND_EMAIL'
				""", String.class)).containsExactly("01055556666");
		assertThat(jdbcTemplate.queryForObject("""
				select variables from notification_message where reference_type = 'FIND_EMAIL'
				""", String.class)).contains("found-me@example.com");

		// 같은 번호로는 하루 3통까지만 보낸다.
		findEmail("김이음", "01055556666");
		findEmail("김이음", "01055556666");
		findEmail("김이음", "01055556666");
		assertThat(jdbcTemplate.queryForObject("""
				select count(*) from notification_message where reference_type = 'FIND_EMAIL' and recipient = '01055556666'
				""", Long.class)).isEqualTo(3);
	}

	@Test
	void 내_1대1_문의는_하나씩_볼_수_있고_남의_문의는_404다() throws Exception {
		long ownerId = insertMember("inquiry-owner@example.com", "문의자", null);
		long otherId = insertMember("inquiry-other@example.com", "다른 회원", null);
		long inquiryId = idOf(send(post("/api/v1/support/inquiries"), member(ownerId), """
				{"inquiryType":"배송","title":"배송 문의","content":"언제 오나요?"}
				""").andExpect(status().isCreated()));

		mockMvc.perform(get("/api/v1/support/inquiries/{inquiryId}", inquiryId).with(member(ownerId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.title").value("배송 문의"))
				.andExpect(jsonPath("$.data.status").value("RECEIVED"));
		mockMvc.perform(get("/api/v1/support/inquiries/{inquiryId}", inquiryId).with(member(otherId)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INQUIRY_NOT_FOUND"));
		mockMvc.perform(get("/api/v1/support/inquiries/{inquiryId}", inquiryId))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void 내_리뷰를_고치거나_지우면_상품의_별점_집계도_바뀌고_지운_품목은_다시_쓸_수_있다() throws Exception {
		long authorId = insertMember("review-author@example.com", "작성자", null);
		long otherId = insertMember("review-other@example.com", "다른 회원", null);
		long productId = insertProduct("리뷰수정 안전모");
		long skuId = insertSku(productId);
		long orderId = insertOrder("REVIEW-EDIT-1", authorId, "DELIVERED");
		long orderItemId = insertOrderItem(orderId, skuId);
		long reviewId = idOf(send(post("/api/v1/products/{productId}/reviews", productId), member(authorId), """
				{"orderItemId":%d,"rating":5,"content":"좋아요"}
				""".formatted(orderItemId)).andExpect(status().isCreated()));
		String reviewPath = "/api/v1/products/" + productId + "/reviews/" + reviewId;

		send(patch(reviewPath), member(otherId), "{\"rating\":1}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("REVIEW_NOT_FOUND"));
		send(patch(reviewPath), member(authorId), "{\"rating\":3,\"content\":\" 써 보니 보통이에요 \"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.rating").value(3))
				.andExpect(jsonPath("$.data.content").value("써 보니 보통이에요"));
		assertThat(jdbcTemplate.queryForMap("select review_count, rating_sum from product where id = ?", productId))
				.containsEntry("REVIEW_COUNT", 1).containsEntry("RATING_SUM", 3);
		send(patch(reviewPath), member(authorId), "{\"rating\":6}").andExpect(status().isBadRequest());

		mockMvc.perform(delete(reviewPath).with(member(authorId))).andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForMap("select review_count, rating_sum from product where id = ?", productId))
				.containsEntry("REVIEW_COUNT", 0).containsEntry("RATING_SUM", 0);
		mockMvc.perform(get("/api/v1/me/reviewable-items").with(member(authorId)))
				.andExpect(jsonPath("$.data[*].orderItemId").value(hasItem(Math.toIntExact(orderItemId))));
	}

	@Test
	void 내_상품_문의는_답변_전에만_지울_수_있다() throws Exception {
		long authorId = insertMember("question-author@example.com", "작성자", null);
		long otherId = insertMember("question-other@example.com", "다른 회원", null);
		long productId = insertProduct("문의삭제 안전모");
		insertSku(productId);
		String questions = "/api/v1/products/" + productId + "/questions";
		long waitingId = idOf(send(post(questions), member(authorId), """
				{"title":"사이즈 문의","content":"L 사이즈 둘레가 얼마인가요?"}
				""").andExpect(status().isCreated()));
		long answeredId = idOf(send(post(questions), member(authorId), """
				{"title":"인증 문의","content":"KC 인증 제품인가요?"}
				""").andExpect(status().isCreated()));
		jdbcTemplate.update("update product_question set status = 'ANSWERED', answer = '네' where id = ?", answeredId);
		entityManager.clear();

		mockMvc.perform(delete(questions + "/" + waitingId).with(member(otherId))).andExpect(status().isNotFound());
		mockMvc.perform(delete(questions + "/" + answeredId).with(member(authorId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PRODUCT_QUESTION_ANSWERED"));
		mockMvc.perform(delete(questions + "/" + waitingId).with(member(authorId))).andExpect(status().isOk());

		mockMvc.perform(get(questions))
				.andExpect(jsonPath("$.data.content[*].id").value(not(hasItem(Math.toIntExact(waitingId)))))
				.andExpect(jsonPath("$.data.content[*].id").value(hasItem(Math.toIntExact(answeredId))));
	}

	private ResultActions findEmail(String name, String phone) throws Exception {
		return send(post("/api/v1/auth/find-email"), null, """
				{"name":"%s","phone":"%s"}
				""".formatted(name, phone));
	}

	private ResultActions send(MockHttpServletRequestBuilder request, RequestPostProcessor user, String body)
			throws Exception {
		request.contentType(MediaType.APPLICATION_JSON).content(body);
		return mockMvc.perform(user == null ? request : request.with(user));
	}

	private static long idOf(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.data.id"))
				.longValue();
	}

	private static RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}

	private static RequestPostProcessor admin(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}

	private long insertMember(String email, String name, String phone) {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, phone, role, status, created_at, updated_at)
				values (?, 'hash', ?, ?, 'USER', 'ACTIVE', now(), now())
				""", email, name, phone);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private long insertProduct(String name) {
		jdbcTemplate.update("""
				insert into product (name, base_price, price_visible, status, created_at, updated_at)
				values (?, 30000, true, 'ON_SALE', now(), now())
				""", name);
		return jdbcTemplate.queryForObject("select id from product where name = ?", Long.class, name);
	}

	private long insertSku(long productId) {
		jdbcTemplate.update("""
				insert into product_sku (product_id, option_name, price, stock, version) values (?, '기본', 30000, 10, 0)
				""", productId);
		return jdbcTemplate.queryForObject("select id from product_sku where product_id = ?", Long.class, productId);
	}

	private long insertOrder(String orderNo, long memberId, String status) {
		jdbcTemplate.update("""
				insert into orders (order_no, member_id, status, total_amount, item_amount, discount_amount,
				                    shipping_fee, order_name, recipient, expires_at, version, created_at, updated_at)
				values (?, ?, ?, 30000, 30000, 0, 0, '안전용품', '홍길동', now(), 0, now(), now())
				""", orderNo, memberId, status);
		return jdbcTemplate.queryForObject("select id from orders where order_no = ?", Long.class, orderNo);
	}

	private long insertOrderItem(long orderId, long skuId) {
		jdbcTemplate.update("""
				insert into order_item (order_id, sku_id, product_name, option_name, order_price, quantity, status)
				select ?, s.id, p.name, s.option_name, 30000, 1, 'ORDERED' from product_sku s
				join product p on p.id = s.product_id where s.id = ?
				""", orderId, skuId);
		return jdbcTemplate.queryForObject("select max(id) from order_item where order_id = ?", Long.class, orderId);
	}
}
