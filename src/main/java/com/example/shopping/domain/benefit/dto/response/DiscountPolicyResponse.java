package com.example.shopping.domain.benefit.dto.response;

import java.util.List;

import com.example.shopping.domain.benefit.entity.BusinessDiscountScope;
import com.example.shopping.domain.benefit.entity.CouponBenefitType;
import com.example.shopping.domain.benefit.entity.DiscountPolicy;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 쇼핑몰 공통 할인 설정(#283)
 *
 * @param business      사업자 회원 할인
 * @param firstPurchase 첫 구매 할인
 */
public record DiscountPolicyResponse(Business business, FirstPurchase firstPurchase) {

	/**
	 * 사업자 회원 할인. 승인한 사업자 회원의 주문에 자동으로 적용한다. 적용 상품 금액 × 할인율(원 미만 버림)
	 *
	 * @param enabled        켜져 있는지
	 * @param rate           할인율(%)
	 * @param scope          적용 상품. ALL(모든 상품), CATEGORIES(categoryIds와 하위 카테고리 상품)
	 * @param categoryIds    적용 카테고리(ID 순). scope가 ALL이면 빈 배열
	 * @param couponStacking 쿠폰을 쓴 주문에도 함께 할인하는지
	 */
	@Schema(name = "BusinessDiscountResponse")
	public record Business(boolean enabled, int rate, BusinessDiscountScope scope, List<Long> categoryIds,
			boolean couponStacking) {
	}

	/**
	 * 첫 구매 할인. 결제를 마친 주문(취소·만료 제외)이 없는 회원의 주문에 자동으로 적용한다.
	 *
	 * @param enabled            켜져 있는지
	 * @param benefitType        할인 방식. RATE(정률, %), AMOUNT(정액, 원)
	 * @param benefitValue       할인 값
	 * @param maxDiscountAmount  최대 할인 금액(원). 없으면 null
	 * @param minimumOrderAmount 최소 상품 금액(원, 할인 전)
	 * @param couponStacking     쿠폰을 쓴 주문에도 함께 할인하는지
	 */
	@Schema(name = "FirstPurchaseDiscountResponse")
	public record FirstPurchase(boolean enabled, CouponBenefitType benefitType, long benefitValue,
			Long maxDiscountAmount, long minimumOrderAmount, boolean couponStacking) {
	}

	public static DiscountPolicyResponse from(DiscountPolicy policy) {
		return new DiscountPolicyResponse(
				new Business(policy.isBusinessDiscountEnabled(), policy.getBusinessDiscountRate(),
						policy.getBusinessDiscountScope(),
						policy.getBusinessCategoryIds().stream().sorted().toList(), policy.isBusinessCouponStacking()),
				new FirstPurchase(policy.isFirstPurchaseEnabled(), policy.getFirstPurchaseBenefitType(),
						policy.getFirstPurchaseBenefitValue(), policy.getFirstPurchaseMaxDiscountAmount(),
						policy.getFirstPurchaseMinimumOrderAmount(), policy.isFirstPurchaseCouponStacking()));
	}
}
