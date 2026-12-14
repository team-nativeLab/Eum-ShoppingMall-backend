package com.example.shopping.domain.benefit.dto.response;

/**
 * 고객 화면의 할인 안내(#283): 쇼핑몰 공통 할인과 쿠폰 사용 규칙
 *
 * @param business      사업자 회원 할인
 * @param firstPurchase 첫 구매 할인
 * @param coupon        쿠폰 사용 규칙
 */
public record BenefitPolicyResponse(DiscountPolicyResponse.Business business,
		DiscountPolicyResponse.FirstPurchase firstPurchase, CouponPolicyResponse coupon) {

	public static BenefitPolicyResponse of(DiscountPolicyResponse discount, CouponPolicyResponse coupon) {
		return new BenefitPolicyResponse(discount.business(), discount.firstPurchase(), coupon);
	}
}
