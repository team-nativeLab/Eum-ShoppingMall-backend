package com.example.shopping;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

/** 리뷰 신고(1-2): 중복 409, 내 리뷰 400, 관리자 목록·처리 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ReviewReportApiTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private long authorId;
	private long reporterId;
	private long adminId;
	private long productId;
	private long reviewId;

	@BeforeEach
	void setUp() {
		authorId = insertMember("author@example.com", "김작성", "USER");
		reporterId = insertMember("reporter@example.com", "이신고", "USER");
		adminId = insertMember("report-admin@example.com", "관리자", "ADMIN");
		productId = insertProduct("신고 테스트 안전화");
		reviewId = insertReview(productId, authorId, "광고 문구가 들어간 리뷰", true);
	}

	@Test
	void 신고하면_접수되고_관리자_목록에_보인다() throws Exception {
		report(reporterId, productId, reviewId, "{\"reason\":\"SPAM\",\"detail\":\" 광고 링크가 있어요 \"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.reviewId").value(reviewId))
				.andExpect(jsonPath("$.data.reason").value("SPAM"))
				.andExpect(jsonPath("$.data.detail").value("광고 링크가 있어요"))
				.andExpect(jsonPath("$.data.status").value("RECEIVED"));

		mockMvc.perform(get("/api/v1/admin/review-reports").with(admin()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].reviewId").value(reviewId))
				.andExpect(jsonPath("$.data.content[0].productId").value(productId))
				.andExpect(jsonPath("$.data.content[0].productName").value("신고 테스트 안전화"))
				.andExpect(jsonPath("$.data.content[0].reviewAuthorId").value(authorId))
				.andExpect(jsonPath("$.data.content[0].reviewContent").value("광고 문구가 들어간 리뷰"))
				.andExpect(jsonPath("$.data.content[0].reviewVisible").value(true))
				.andExpect(jsonPath("$.data.content[0].reviewDeleted").value(false))
				.andExpect(jsonPath("$.data.content[0].reporterId").value(reporterId))
				.andExpect(jsonPath("$.data.content[0].reporterName").value("이신고"))
				.andExpect(jsonPath("$.data.content[0].status").value("RECEIVED"));
		mockMvc.perform(get("/api/v1/admin/review-reports").param("status", "RESOLVED").with(admin()))
				.andExpect(jsonPath("$.data.totalElements").value(0));
	}

	@Test
	void 같은_리뷰를_다시_신고하면_409이고_내_리뷰를_신고하면_400이다() throws Exception {
		report(reporterId, productId, reviewId, "{\"reason\":\"ABUSE\"}").andExpect(status().isCreated());
		report(reporterId, productId, reviewId, "{\"reason\":\"OTHER\",\"detail\":\"다시\"}")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("REVIEW_REPORT_DUPLICATED"));
		report(authorId, productId, reviewId, "{\"reason\":\"SPAM\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("REVIEW_REPORT_OWN_REVIEW"));
	}

	@Test
	void 보이지_않거나_다른_상품의_리뷰는_404이고_로그인과_사유가_필요하다() throws Exception {
		long hiddenReview = insertReview(productId, authorId, "숨긴 리뷰", false);
		long otherProduct = insertProduct("다른 상품");
		report(reporterId, productId, hiddenReview, "{\"reason\":\"SPAM\"}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("REVIEW_NOT_FOUND"));
		report(reporterId, otherProduct, reviewId, "{\"reason\":\"SPAM\"}")
				.andExpect(status().isNotFound());
		mockMvc.perform(post("/api/v1/products/{p}/reviews/{r}/reports", productId, reviewId).with(anonymous())
						.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"SPAM\"}"))
				.andExpect(status().isUnauthorized());
		report(reporterId, productId, reviewId, "{}").andExpect(status().isBadRequest());
		report(reporterId, productId, reviewId, "{\"reason\":\"WHATEVER\"}").andExpect(status().isBadRequest());
	}

	@Test
	void 관리자가_처리_상태와_메모를_바꾸고_리뷰를_지워도_신고는_남는다() throws Exception {
		String body = report(reporterId, productId, reviewId, "{\"reason\":\"PRIVACY\"}")
				.andReturn().getResponse().getContentAsString();
		long reportId = ((Number) JsonPath.read(body, "$.data.id")).longValue();

		update(reportId, "{\"status\":\"RESOLVED\",\"adminMemo\":\"전화번호 노출 확인\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("RESOLVED"))
				.andExpect(jsonPath("$.data.adminMemo").value("전화번호 노출 확인"))
				.andExpect(jsonPath("$.data.handledAt").exists())
				.andExpect(jsonPath("$.data.handledBy").value(adminId));
		update(reportId, "{\"status\":\"RECEIVED\"}")
				.andExpect(jsonPath("$.data.status").value("RECEIVED"))
				.andExpect(jsonPath("$.data.handledAt").doesNotExist())
				.andExpect(jsonPath("$.data.adminMemo").value("전화번호 노출 확인"));
		update(reportId, "{\"status\":\"REJECTED\",\"adminMemo\":\"\"}")
				.andExpect(jsonPath("$.data.status").value("REJECTED"))
				.andExpect(jsonPath("$.data.adminMemo").doesNotExist());
		update(999_999L, "{\"status\":\"RESOLVED\"}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("REVIEW_REPORT_NOT_FOUND"));

		// 작성자가 리뷰를 지워도 신고와 신고 당시 내용은 남는다.
		mockMvc.perform(delete("/api/v1/products/{p}/reviews/{r}", productId, reviewId).with(member(authorId)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/admin/review-reports").with(admin()))
				.andExpect(jsonPath("$.data.content[0].reviewDeleted").value(true))
				.andExpect(jsonPath("$.data.content[0].reviewVisible").doesNotExist())
				.andExpect(jsonPath("$.data.content[0].reviewContent").value("광고 문구가 들어간 리뷰"));
	}

	@Test
	void 회원은_신고_목록을_보거나_처리할_수_없다() throws Exception {
		mockMvc.perform(get("/api/v1/admin/review-reports").with(member(reporterId))).andExpect(status().isForbidden());
		mockMvc.perform(patch("/api/v1/admin/review-reports/{id}", 1).with(member(reporterId))
						.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RESOLVED\"}"))
				.andExpect(status().isForbidden());
	}

	private ResultActions report(long memberId, long product, long review, String body) throws Exception {
		return mockMvc.perform(post("/api/v1/products/{p}/reviews/{r}/reports", product, review).with(member(memberId))
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions update(long reportId, String body) throws Exception {
		return mockMvc.perform(patch("/api/v1/admin/review-reports/{id}", reportId).with(admin())
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}

	private RequestPostProcessor admin() {
		return jwt().jwt(token -> token.subject(String.valueOf(adminId)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}

	private long insertMember(String email, String name, String role) {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values (?, 'hash', ?, ?, 'ACTIVE', now(), now())
				""", email, name, role);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private long insertProduct(String name) {
		jdbcTemplate.update("""
				insert into product (name, base_price, price_visible, status, created_at, updated_at)
				values (?, 30000, true, 'ON_SALE', now(), now())
				""", name);
		return jdbcTemplate.queryForObject("select id from product where name = ?", Long.class, name);
	}

	/** 배송이 끝난 주문 품목을 만들고 그 품목의 리뷰를 넣는다. */
	private long insertReview(long product, long memberId, String content, boolean visible) {
		String option = "옵션-" + content.hashCode();
		jdbcTemplate.update("insert into product_sku (product_id, option_name, price, stock, version) values (?, ?, 30000, 10, 0)",
				product, option);
		long skuId = jdbcTemplate.queryForObject("select id from product_sku where product_id = ? and option_name = ?",
				Long.class, product, option);
		String orderNo = "RR-" + Math.abs(content.hashCode());
		jdbcTemplate.update("""
				insert into orders (order_no, member_id, status, total_amount, item_amount, discount_amount,
				                    shipping_fee, order_name, recipient, expires_at, version, created_at, updated_at)
				values (?, ?, 'DELIVERED', 30000, 30000, 0, 0, '안전용품', '홍길동', now(), 0, now(), now())
				""", orderNo, memberId);
		long orderId = jdbcTemplate.queryForObject("select id from orders where order_no = ?", Long.class, orderNo);
		jdbcTemplate.update("""
				insert into order_item (order_id, sku_id, product_name, option_name, order_price, quantity, status)
				values (?, ?, '신고 테스트 상품', ?, 30000, 1, 'ORDERED')
				""", orderId, skuId, option);
		long itemId = jdbcTemplate.queryForObject("select id from order_item where order_id = ?", Long.class, orderId);
		jdbcTemplate.update("""
				insert into product_review (product_id, member_id, order_item_id, rating, content, option_label, visible,
				                            created_at, updated_at)
				values (?, ?, ?, 5, ?, ?, ?, now(), now())
				""", product, memberId, itemId, content, option, visible);
		return jdbcTemplate.queryForObject("select id from product_review where order_item_id = ?", Long.class, itemId);
	}
}
