package com.example.shopping;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.UUID;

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

/** 쿠폰 종류·적용 대상·회원 유형과 관리자 발급(#283) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CouponTargetApiTests {

	private static final long ADMIN_ID = 900L;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void 쿠폰은_종류와_쓸_수_있는_상품_회원을_정하고_보내지_않으면_모든_상품_회원의_주문_쿠폰이다() throws Exception {
		long productA = insertProduct("안전모");
		long productB = insertProduct("안전화");
		long categoryId = createCategory("coupon-target");

		create(coupon("DOWNLOAD", null, ""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.couponType").value("ORDER"))
				.andExpect(jsonPath("$.data.targetType").value("ALL"))
				.andExpect(jsonPath("$.data.memberTarget").value("ALL"))
				.andExpect(jsonPath("$.data.productIds.length()").value(0))
				.andExpect(jsonPath("$.data.categoryIds.length()").value(0));

		create(coupon("DOWNLOAD", null, ",\"couponType\":\"PRODUCT\",\"targetType\":\"PRODUCTS\""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COUPON_TARGET_REQUIRED"));
		create(coupon("DOWNLOAD", null, ",\"targetType\":\"PRODUCTS\",\"productIds\":[999999]"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
		create(coupon("DOWNLOAD", null, ",\"targetType\":\"CATEGORIES\",\"categoryIds\":[]"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COUPON_TARGET_REQUIRED"));
		create(coupon("DOWNLOAD", null, ",\"targetType\":\"CATEGORIES\",\"categoryIds\":[999999]"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));

		// 대상 종류에 맞지 않는 ID는 저장하지 않는다.
		String body = create(coupon("DOWNLOAD", null, (",\"couponType\":\"PRODUCT\",\"targetType\":\"PRODUCTS\","
				+ "\"memberTarget\":\"BUSINESS\",\"productIds\":[%d,%d,%d],\"categoryIds\":[%d]")
				.formatted(productB, productA, productA, categoryId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.couponType").value("PRODUCT"))
				.andExpect(jsonPath("$.data.memberTarget").value("BUSINESS"))
				.andExpect(jsonPath("$.data.productIds.length()").value(2))
				.andExpect(jsonPath("$.data.productIds[0]").value(Math.min(productA, productB)))
				.andExpect(jsonPath("$.data.categoryIds.length()").value(0))
				.andReturn().getResponse().getContentAsString();
		long couponId = ((Number) JsonPath.read(body, "$.data.id")).longValue();

		mockMvc.perform(put("/api/v1/admin/coupons/{couponId}", couponId).with(admin())
						.contentType(MediaType.APPLICATION_JSON)
						.content(coupon("DOWNLOAD", null,
								",\"targetType\":\"CATEGORIES\",\"categoryIds\":[%d]".formatted(categoryId))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.couponType").value("ORDER"))
				.andExpect(jsonPath("$.data.targetType").value("CATEGORIES"))
				.andExpect(jsonPath("$.data.memberTarget").value("ALL"))
				.andExpect(jsonPath("$.data.productIds.length()").value(0))
				.andExpect(jsonPath("$.data.categoryIds[0]").value(categoryId));
	}

	@Test
	void 관리자_발급_쿠폰은_고른_회원에게만_가고_건너뛴_까닭을_알려_준다() throws Exception {
		long first = insertMember("ACTIVE", null);
		long second = insertMember("ACTIVE", null);
		long third = insertMember("ACTIVE", null);
		long business = insertMember("ACTIVE", "APPROVED");
		long suspended = insertMember("SUSPENDED", null);
		long couponId = createId(coupon("ADMIN", 2, ",\"memberTarget\":\"PERSONAL\""));

		issue(couponId, "[%d,%d,%d,%d,%d,999999,%d]".formatted(first, second, third, business, suspended, first))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.issuedCount").value(2))
				.andExpect(jsonPath("$.data.skipped.length()").value(4))
				.andExpect(jsonPath("$.data.skipped[?(@.memberId == %d)].reason".formatted(business))
						.value(hasItem("MEMBER_TARGET_MISMATCH")))
				.andExpect(jsonPath("$.data.skipped[?(@.memberId == %d)].reason".formatted(suspended))
						.value(hasItem("MEMBER_NOT_ACTIVE")))
				.andExpect(jsonPath("$.data.skipped[?(@.memberId == 999999)].reason").value(hasItem("MEMBER_NOT_FOUND")))
				.andExpect(jsonPath("$.data.skipped[?(@.memberId == %d)].reason".formatted(third))
						.value(hasItem("LIMIT_REACHED")));
		// 발급 수량이 다 찬 쿠폰은 더 발급하지 않는다.
		issue(couponId, "[%d]".formatted(third))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_NOT_ISSUABLE"));
		long unlimited = createId(coupon("ADMIN", null, ""));
		issue(unlimited, "[%d]".formatted(first)).andExpect(jsonPath("$.data.issuedCount").value(1));
		issue(unlimited, "[%d,%d]".formatted(first, business))
				.andExpect(jsonPath("$.data.issuedCount").value(1))
				.andExpect(jsonPath("$.data.skipped[0].memberId").value(first))
				.andExpect(jsonPath("$.data.skipped[0].reason").value("ALREADY_ISSUED"));
		issue(unlimited, "[]").andExpect(status().isBadRequest());

		// 관리자 발급 쿠폰은 받은 회원에게만 보이고, 받기 버튼으로는 받을 수 없다.
		mockMvc.perform(get("/api/v1/me/coupons/offers").with(member(first)))
				.andExpect(jsonPath("$.data[?(@.id == %d)].acquired".formatted(couponId)).value(hasItem(true)));
		mockMvc.perform(get("/api/v1/me/coupons/offers").with(member(third)))
				.andExpect(jsonPath("$.data[*].id").value(not(hasItem((int) couponId))));
		mockMvc.perform(post("/api/v1/me/coupons/{couponId}/download", couponId).with(member(third)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("COUPON_NOT_FOUND"));
		mockMvc.perform(get("/api/v1/me/coupons").with(member(first)))
				.andExpect(jsonPath("$.data[?(@.couponId == %d)].memberTarget".formatted(couponId))
						.value(hasItem("PERSONAL")))
				.andExpect(jsonPath("$.data[?(@.couponId == %d)].couponType".formatted(couponId))
						.value(hasItem("ORDER")));

		long paused = createId(coupon("ADMIN", null, ",\"paused\":true"));
		issue(paused, "[%d]".formatted(first))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_NOT_ISSUABLE"));
		issue(999_999L, "[%d]".formatted(first))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("COUPON_NOT_FOUND"));
	}

	@Test
	void 회원_유형이_맞지_않는_쿠폰은_보이지_않고_받거나_등록할_수_없으며_자동_발급도_하지_않는다() throws Exception {
		long personal = insertMember("ACTIVE", null);
		long business = insertMember("ACTIVE", "APPROVED");
		long pending = insertMember("ACTIVE", "PENDING");
		long businessDownload = createId(coupon("DOWNLOAD", null, ",\"memberTarget\":\"BUSINESS\""));
		long personalAutomatic = createId(coupon("AUTOMATIC", null, ",\"memberTarget\":\"PERSONAL\""));
		String code = "BIZ" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
		createId(couponWithCode(code, "CODE", ",\"memberTarget\":\"BUSINESS\""));

		mockMvc.perform(get("/api/v1/me/coupons/offers").with(member(personal)))
				.andExpect(jsonPath("$.data[*].id").value(not(hasItem((int) businessDownload))))
				.andExpect(jsonPath("$.data[?(@.id == %d)].acquired".formatted(personalAutomatic)).value(hasItem(true)));
		mockMvc.perform(post("/api/v1/me/coupons/{couponId}/download", businessDownload).with(member(personal)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_MEMBER_TARGET_MISMATCH"));
		// 승인 전(확인 중)인 사업자 회원은 사업자 회원이 아니다.
		mockMvc.perform(post("/api/v1/me/coupons/{couponId}/download", businessDownload).with(member(pending)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_MEMBER_TARGET_MISMATCH"));
		mockMvc.perform(post("/api/v1/me/coupons/redeem").with(member(personal))
						.contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"%s\"}".formatted(code)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("COUPON_MEMBER_TARGET_MISMATCH"));

		mockMvc.perform(get("/api/v1/me/coupons/offers").with(member(business)))
				.andExpect(jsonPath("$.data[?(@.id == %d)].acquired".formatted(businessDownload)).value(hasItem(false)))
				.andExpect(jsonPath("$.data[*].id").value(not(hasItem((int) personalAutomatic))));
		mockMvc.perform(post("/api/v1/me/coupons/{couponId}/download", businessDownload).with(member(business)))
				.andExpect(status().isCreated());
		mockMvc.perform(post("/api/v1/me/coupons/redeem").with(member(business))
						.contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"%s\"}".formatted(code)))
				.andExpect(status().isCreated());
		mockMvc.perform(get("/api/v1/me/coupons").with(member(business)))
				.andExpect(jsonPath("$.data.length()").value(2))
				.andExpect(jsonPath("$.data[*].couponId").value(not(hasItem((int) personalAutomatic))));
	}

	private String coupon(String issueMethod, Integer issueLimit, String extra) {
		return couponWithCode("T" + UUID.randomUUID().toString().substring(0, 8), issueMethod, extra)
				.replace("\"issueLimit\":null", "\"issueLimit\":" + issueLimit);
	}

	private String couponWithCode(String code, String issueMethod, String extra) {
		LocalDate today = LocalDate.now();
		String json = """
				{"name":"대상 쿠폰","code":"%s","benefitType":"AMOUNT","benefitValue":1000,"maxDiscountAmount":null,
				 "minimumOrderAmount":0,"issueMethod":"%s","issueLimit":null,"validityMode":"PERIOD",
				 "startsAt":"%s","endsAt":"%s","notice":"안내"%s}
				""".formatted(code, issueMethod, today, today.plusDays(5), extra);
		// paused를 extra로 보내면 그 값을 쓴다.
		return json.contains("\"paused\"") ? json : json.replace("\"notice\":\"안내\"", "\"paused\":false,\"notice\":\"안내\"");
	}

	private ResultActions create(String json) throws Exception {
		return mockMvc.perform(post("/api/v1/admin/coupons").with(admin())
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private long createId(String json) throws Exception {
		String body = create(json).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.data.id")).longValue();
	}

	private ResultActions issue(long couponId, String memberIds) throws Exception {
		return mockMvc.perform(post("/api/v1/admin/coupons/{couponId}/issues", couponId).with(admin())
				.contentType(MediaType.APPLICATION_JSON).content("{\"memberIds\":%s}".formatted(memberIds)));
	}

	private long createCategory(String slug) throws Exception {
		String body = mockMvc.perform(post("/api/v1/admin/categories").with(admin())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"보호구\",\"slug\":\"%s\"}".formatted(slug)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.data.id")).longValue();
	}

	private long insertMember(String memberStatus, String businessStatus) {
		String email = UUID.randomUUID() + "@example.com";
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, business_status, created_at, updated_at)
				values (?, 'not-used', '구매자', 'USER', ?, ?, now(), now())
				""", email, memberStatus, businessStatus);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private long insertProduct(String name) {
		jdbcTemplate.update("""
				insert into product (name, base_price, price_visible, status, created_at, updated_at)
				values (?, 10000, true, 'ON_SALE', now(), now())
				""", name);
		return jdbcTemplate.queryForObject("select max(id) from product where name = ?", Long.class, name);
	}

	private RequestPostProcessor admin() {
		return jwt().jwt(token -> token.subject(String.valueOf(ADMIN_ID)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}

	private RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}
}
