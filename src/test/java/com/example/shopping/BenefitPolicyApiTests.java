package com.example.shopping;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

/** 쇼핑몰 공통 할인 설정과 쿠폰 사용 설정(#283): 관리자 조회·변경과 고객 할인 안내 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class BenefitPolicyApiTests {

	private static final long ADMIN_ID = 900L;

	@Autowired
	private MockMvc mockMvc;

	@Test
	void 저장하기_전에는_할인은_꺼져_있고_쿠폰은_모두_허용이며_고객은_로그인_없이_본다() throws Exception {
		mockMvc.perform(get("/api/v1/admin/discount-policy").with(admin()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.business.enabled").value(false))
				.andExpect(jsonPath("$.data.business.rate").value(0))
				.andExpect(jsonPath("$.data.business.scope").value("ALL"))
				.andExpect(jsonPath("$.data.business.categoryIds.length()").value(0))
				.andExpect(jsonPath("$.data.firstPurchase.enabled").value(false))
				.andExpect(jsonPath("$.data.firstPurchase.benefitType").value("RATE"))
				.andExpect(jsonPath("$.data.firstPurchase.maxDiscountAmount").doesNotExist());
		mockMvc.perform(get("/api/v1/admin/coupon-policy").with(admin()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.allowProductAndOrderCoupon").value(true))
				.andExpect(jsonPath("$.data.allowCouponWithPoints").value(true))
				.andExpect(jsonPath("$.data.restoreOnCancel").value(true))
				.andExpect(jsonPath("$.data.restoreOnFullReturn").value(true));
		mockMvc.perform(get("/api/v1/discount-policy"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.business.enabled").value(false))
				.andExpect(jsonPath("$.data.firstPurchase.enabled").value(false))
				.andExpect(jsonPath("$.data.coupon.allowCouponWithPoints").value(true));
	}

	@Test
	void 할인_설정을_바꾸면_고객_안내에도_보이고_값이_맞지_않으면_거절한다() throws Exception {
		long categoryId = createCategory("protective-gear");

		updateDiscount(business(true, 0, "ALL", "[]"), firstPurchase(false, "RATE", 0, null, 0))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("DISCOUNT_POLICY_INVALID"));
		updateDiscount(business(true, 5, "CATEGORIES", "[]"), firstPurchase(false, "RATE", 0, null, 0))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("DISCOUNT_POLICY_INVALID"));
		updateDiscount(business(true, 5, "CATEGORIES", "[999999]"), firstPurchase(false, "RATE", 0, null, 0))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
		updateDiscount(business(false, 0, "ALL", "[]"), firstPurchase(true, "AMOUNT", 0, null, 0))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("DISCOUNT_POLICY_INVALID"));
		updateDiscount(business(false, 0, "ALL", "[]"), firstPurchase(true, "RATE", 101, null, 0))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COUPON_INVALID_RATE"));
		updateDiscount(business(true, 101, "ALL", "[]"), firstPurchase(false, "RATE", 0, null, 0))
				.andExpect(status().isBadRequest());

		updateDiscount(business(true, 5, "CATEGORIES", "[" + categoryId + "]"),
				firstPurchase(true, "AMOUNT", 3000, null, 20000))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.business.enabled").value(true))
				.andExpect(jsonPath("$.data.business.rate").value(5))
				.andExpect(jsonPath("$.data.business.scope").value("CATEGORIES"))
				.andExpect(jsonPath("$.data.business.categoryIds[0]").value(categoryId))
				.andExpect(jsonPath("$.data.business.couponStacking").value(false))
				.andExpect(jsonPath("$.data.firstPurchase.benefitType").value("AMOUNT"))
				.andExpect(jsonPath("$.data.firstPurchase.benefitValue").value(3000))
				.andExpect(jsonPath("$.data.firstPurchase.minimumOrderAmount").value(20000));
		mockMvc.perform(get("/api/v1/discount-policy"))
				.andExpect(jsonPath("$.data.business.rate").value(5))
				.andExpect(jsonPath("$.data.firstPurchase.benefitValue").value(3000));

		// 전체 상품으로 바꾸면 고른 카테고리는 지운다.
		updateDiscount(business(true, 7, "ALL", "[" + categoryId + "]"), firstPurchase(false, "RATE", 10, 5000L, 0))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.business.categoryIds.length()").value(0))
				.andExpect(jsonPath("$.data.firstPurchase.enabled").value(false))
				.andExpect(jsonPath("$.data.firstPurchase.maxDiscountAmount").value(5000));
	}

	@Test
	void 쿠폰_설정은_모든_값을_받고_관리자만_바꾼다() throws Exception {
		mockMvc.perform(put("/api/v1/admin/coupon-policy").with(admin()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"allowProductAndOrderCoupon\":false}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(put("/api/v1/admin/coupon-policy").with(member()).contentType(MediaType.APPLICATION_JSON)
						.content(couponPolicy(false, false, false, false)))
				.andExpect(status().isForbidden());
		mockMvc.perform(put("/api/v1/admin/coupon-policy").with(admin()).contentType(MediaType.APPLICATION_JSON)
						.content(couponPolicy(false, false, true, false)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.allowProductAndOrderCoupon").value(false))
				.andExpect(jsonPath("$.data.allowCouponWithPoints").value(false))
				.andExpect(jsonPath("$.data.restoreOnCancel").value(true))
				.andExpect(jsonPath("$.data.restoreOnFullReturn").value(false));
		mockMvc.perform(get("/api/v1/discount-policy"))
				.andExpect(jsonPath("$.data.coupon.allowProductAndOrderCoupon").value(false))
				.andExpect(jsonPath("$.data.coupon.restoreOnFullReturn").value(false));
	}

	private ResultActions updateDiscount(String business, String firstPurchase) throws Exception {
		return mockMvc.perform(put("/api/v1/admin/discount-policy").with(admin())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"business\":%s,\"firstPurchase\":%s}".formatted(business, firstPurchase)));
	}

	private static String business(boolean enabled, int rate, String scope, String categoryIds) {
		return "{\"enabled\":%s,\"rate\":%d,\"scope\":\"%s\",\"categoryIds\":%s,\"couponStacking\":false}"
				.formatted(enabled, rate, scope, categoryIds);
	}

	private static String firstPurchase(boolean enabled, String type, long value, Long max, long minimum) {
		return ("{\"enabled\":%s,\"benefitType\":\"%s\",\"benefitValue\":%d,\"maxDiscountAmount\":%s,"
				+ "\"minimumOrderAmount\":%d,\"couponStacking\":true}").formatted(enabled, type, value, max, minimum);
	}

	private static String couponPolicy(boolean combine, boolean withPoints, boolean onCancel, boolean onReturn) {
		return ("{\"allowProductAndOrderCoupon\":%s,\"allowCouponWithPoints\":%s,\"restoreOnCancel\":%s,"
				+ "\"restoreOnFullReturn\":%s}").formatted(combine, withPoints, onCancel, onReturn);
	}

	private long createCategory(String slug) throws Exception {
		String body = mockMvc.perform(post("/api/v1/admin/categories").with(admin())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"보호구\",\"slug\":\"%s\"}".formatted(slug)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.data.id")).longValue();
	}

	private RequestPostProcessor admin() {
		return jwt().jwt(token -> token.subject(String.valueOf(ADMIN_ID)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}

	private RequestPostProcessor member() {
		return jwt().jwt(token -> token.subject("901"))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}
}
