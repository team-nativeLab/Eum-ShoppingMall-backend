package com.example.shopping.domain.benefit.dto.response;

import java.time.LocalDateTime;
import java.util.List;

import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponBenefitType;
import com.example.shopping.domain.benefit.entity.CouponMemberTarget;
import com.example.shopping.domain.benefit.entity.CouponTargetType;
import com.example.shopping.domain.benefit.entity.CouponType;
import com.example.shopping.domain.benefit.entity.MemberCoupon;
import com.example.shopping.domain.benefit.entity.MemberCouponStatus;

/**
 * 내가 받은 쿠폰(#256). 주문할 때 id를 주문 쿠폰은 memberCouponId로, 상품 쿠폰은 그 주문 상품의 items[].memberCouponId로 보낸다.
 *
 * @param id                받은 쿠폰 ID. 주문(POST /api/v1/orders)의 memberCouponId(주문 쿠폰)나 items[].memberCouponId(상품 쿠폰)
 * @param couponId          쿠폰 ID(관리자 쿠폰). 받을 수 있는 쿠폰 목록의 id와 같다
 * @param name              쿠폰 이름
 * @param discountType      할인 방식. RATE(정률, 상품 금액의 %), AMOUNT(정액, 원)
 * @param discountValue     할인 값. RATE면 %, AMOUNT면 원
 * @param maxDiscountAmount 최대 할인 금액(원). 없으면 null(상품 금액까지)
 * @param minOrderAmount    최소 주문 금액(원, 할인 전). 상품 쿠폰은 그 주문 상품 금액, 주문 쿠폰은 대상 상품 금액 합계가 이 값 이상일 때만 쓴다
 * @param issuedAt          받은 시각
 * @param expiresAt         이 시각까지 쓸 수 있다
 * @param status            상태. AVAILABLE(지금 쓸 수 있음), PAUSED(관리자가 중지해 지금은 못 씀), USED(주문에 씀), EXPIRED(기간 지남)
 * @param usedAt            주문에 쓴 시각. 쓰지 않았으면 null
 * @param notice            안내 문구. 없으면 빈 문자열
 * @param couponType        쿠폰 종류(#283). PRODUCT(상품 쿠폰, 주문 상품마다 한 장), ORDER(주문 쿠폰, 주문 한 건에 한 장)
 * @param targetType        쓸 수 있는 상품(#283). ALL(모든 상품), PRODUCTS(productIds), CATEGORIES(categoryIds와 하위 카테고리)
 * @param memberTarget      쓸 수 있는 회원(#283). ALL(모든 회원), BUSINESS(사업자 회원), PERSONAL(사업자 회원이 아닌 회원)
 * @param productIds        쓸 수 있는 상품 ID. targetType이 PRODUCTS가 아니면 빈 배열
 * @param categoryIds       쓸 수 있는 카테고리 ID. targetType이 CATEGORIES가 아니면 빈 배열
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
		String notice,
		CouponType couponType,
		CouponTargetType targetType,
		CouponMemberTarget memberTarget,
		List<Long> productIds,
		List<Long> categoryIds) {

	public static MyCouponResponse of(MemberCoupon memberCoupon, LocalDateTime now) {
		Coupon coupon = memberCoupon.getCoupon();
		return new MyCouponResponse(memberCoupon.getId(), coupon.getId(), coupon.getName(), coupon.getBenefitType(),
				coupon.getBenefitValue(), coupon.getMaxDiscountAmount(), coupon.getMinimumOrderAmount(),
				memberCoupon.getIssuedAt(), memberCoupon.getExpiresAt(), memberCoupon.statusAt(now),
				memberCoupon.getUsedAt(), coupon.getNotice(), coupon.getCouponType(), coupon.getTargetType(),
				coupon.getMemberTarget(), coupon.sortedProductIds(), coupon.sortedCategoryIds());
	}
}
