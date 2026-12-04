package com.example.shopping.domain.benefit.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponBenefitType;
import com.example.shopping.domain.benefit.entity.CouponIssueMethod;

/**
 * 받을 수 있는 쿠폰(#256). 쿠폰 코드는 보내지 않는다.
 *
 * @param id                쿠폰 ID. 받기(POST /api/v1/me/coupons/{couponId}/download)의 couponId
 * @param name              쿠폰 이름
 * @param discountType      할인 방식. RATE(정률 %), AMOUNT(정액 원)
 * @param discountValue     할인 값. RATE면 %, AMOUNT면 원
 * @param maxDiscountAmount 최대 할인 금액(원). 없으면 null
 * @param minOrderAmount    최소 주문 금액(원)
 * @param expiresAt         지금 받으면 이 시각까지 쓸 수 있다
 * @param issueMethod       받는 방법. AUTOMATIC(이미 자동으로 받음), DOWNLOAD(받기 버튼), CODE(코드를 입력해야 받음)
 * @param acquired          이미 받았는지
 * @param notice            안내 문구. 없으면 빈 문자열
 */
public record CouponOfferResponse(
		Long id,
		String name,
		CouponBenefitType discountType,
		long discountValue,
		Long maxDiscountAmount,
		long minOrderAmount,
		LocalDateTime expiresAt,
		CouponIssueMethod issueMethod,
		boolean acquired,
		String notice) {

	public static CouponOfferResponse of(Coupon coupon, boolean acquired, LocalDateTime now) {
		return new CouponOfferResponse(coupon.getId(), coupon.getName(), coupon.getBenefitType(),
				coupon.getBenefitValue(), coupon.getMaxDiscountAmount(), coupon.getMinimumOrderAmount(),
				coupon.expiresAtFor(now), coupon.getIssueMethod(), acquired, coupon.getNotice());
	}
}
