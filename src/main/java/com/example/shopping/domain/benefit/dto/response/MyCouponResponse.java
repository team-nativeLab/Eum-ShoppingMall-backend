package com.example.shopping.domain.benefit.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponBenefitType;
import com.example.shopping.domain.benefit.entity.MemberCoupon;
import com.example.shopping.domain.benefit.entity.MemberCouponStatus;

/**
 * 내가 받은 쿠폰(#256). 주문할 때 id를 memberCouponId로 보낸다.
 *
 * @param id                받은 쿠폰 ID. 주문(POST /api/v1/orders)의 memberCouponId
 * @param couponId          쿠폰 ID(관리자 쿠폰). 받을 수 있는 쿠폰 목록의 id와 같다
 * @param name              쿠폰 이름
 * @param discountType      할인 방식. RATE(정률, 상품 금액의 %), AMOUNT(정액, 원)
 * @param discountValue     할인 값. RATE면 %, AMOUNT면 원
 * @param maxDiscountAmount 최대 할인 금액(원). 없으면 null(상품 금액까지)
 * @param minOrderAmount    최소 주문 금액(원). 상품 금액 합계가 이 값 이상일 때만 쓴다
 * @param issuedAt          받은 시각
 * @param expiresAt         이 시각까지 쓸 수 있다
 * @param status            상태. AVAILABLE(지금 쓸 수 있음), PAUSED(관리자가 중지해 지금은 못 씀), USED(주문에 씀), EXPIRED(기간 지남)
 * @param usedAt            주문에 쓴 시각. 쓰지 않았으면 null
 * @param notice            안내 문구. 없으면 빈 문자열
 */
public record MyCouponResponse(
		Long id,
		Long couponId,
		String name,
		CouponBenefitType discountType,
		long discountValue,
		Long maxDiscountAmount,
		long minOrderAmount,
		LocalDateTime issuedAt,
		LocalDateTime expiresAt,
		MemberCouponStatus status,
		LocalDateTime usedAt,
		String notice) {

	public static MyCouponResponse of(MemberCoupon memberCoupon, LocalDateTime now) {
		Coupon coupon = memberCoupon.getCoupon();
		return new MyCouponResponse(memberCoupon.getId(), coupon.getId(), coupon.getName(), coupon.getBenefitType(),
				coupon.getBenefitValue(), coupon.getMaxDiscountAmount(), coupon.getMinimumOrderAmount(),
				memberCoupon.getIssuedAt(), memberCoupon.getExpiresAt(), memberCoupon.statusAt(now),
				memberCoupon.getUsedAt(), coupon.getNotice());
	}
}
