package com.example.shopping.domain.benefit.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.benefit.dto.request.CouponPolicyRequest;
import com.example.shopping.domain.benefit.dto.request.DiscountPolicyRequest;
import com.example.shopping.domain.benefit.dto.response.CouponPolicyResponse;
import com.example.shopping.domain.benefit.dto.response.DiscountPolicyResponse;
import com.example.shopping.domain.benefit.service.BenefitPolicyService;
import com.example.shopping.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 쇼핑몰 공통 할인(사업자 회원·첫 구매)과 쿠폰 사용 설정(#283). 바꾸면 이후 장바구니·주문에 적용하고, 이미 만든 주문의 금액은 그대로다.
 */
@Tag(name = "할인·쿠폰 설정")
@RestController
@RequiredArgsConstructor
public class AdminBenefitPolicyController {

	private final BenefitPolicyService benefitPolicyService;

	/** 사업자 회원 할인과 첫 구매 할인 설정. 저장하기 전에는 둘 다 꺼져 있다 */
	@GetMapping("/api/v1/admin/discount-policy")
	public ApiResponse<DiscountPolicyResponse> discountPolicy() {
		return ApiResponse.ok(benefitPolicyService.getDiscountPolicy());
	}

	/**
	 * 사업자 회원 할인과 첫 구매 할인 설정 변경. 켠 할인의 값이 0이거나 카테고리 지정인데 카테고리가 없으면 400(DISCOUNT_POLICY_INVALID),
	 * 정률이 100%를 넘으면 400(COUPON_INVALID_RATE), 없는 카테고리는 404(CATEGORY_NOT_FOUND)
	 */
	@PutMapping("/api/v1/admin/discount-policy")
	public ApiResponse<DiscountPolicyResponse> updateDiscountPolicy(@Valid @RequestBody DiscountPolicyRequest request) {
		return ApiResponse.ok(benefitPolicyService.updateDiscountPolicy(request));
	}

	/** 쿠폰 사용 설정(함께 쓰기, 취소·반품 때 돌려주기). 저장하기 전에는 모두 허용 */
	@GetMapping("/api/v1/admin/coupon-policy")
	public ApiResponse<CouponPolicyResponse> couponPolicy() {
		return ApiResponse.ok(benefitPolicyService.getCouponPolicy());
	}

	/** 쿠폰 사용 설정 변경 */
	@PutMapping("/api/v1/admin/coupon-policy")
	public ApiResponse<CouponPolicyResponse> updateCouponPolicy(@Valid @RequestBody CouponPolicyRequest request) {
		return ApiResponse.ok(benefitPolicyService.updateCouponPolicy(request));
	}
}
