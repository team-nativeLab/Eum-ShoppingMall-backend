package com.example.shopping.domain.benefit.entity;

/** 쿠폰·첫 구매 할인이 함께 쓰는 할인 금액 계산(#283) */
public final class DiscountMath {

	private DiscountMath() {
	}

	/**
	 * 할인 금액. 정액은 그 금액, 정률은 base × 비율(원 미만 버림)이고, base와 최대 할인을 넘지 않는다. base가 0 이하면 0
	 *
	 * @param maxDiscountAmount 최대 할인 금액. 없으면 null
	 */
	public static long discount(CouponBenefitType type, long value, Long maxDiscountAmount, long base) {
		if (base <= 0) {
			return 0;
		}
		long raw = type == CouponBenefitType.AMOUNT ? value : Math.floorDiv(Math.multiplyExact(base, value), 100);
		long discount = Math.min(base, raw);
		return maxDiscountAmount == null ? discount : Math.min(discount, maxDiscountAmount);
	}
}
