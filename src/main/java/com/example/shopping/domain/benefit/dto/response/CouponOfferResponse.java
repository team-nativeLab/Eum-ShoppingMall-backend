package com.example.shopping.domain.benefit.dto.response;

import java.time.LocalDateTime;
import java.util.List;

import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponBenefitType;
import com.example.shopping.domain.benefit.entity.CouponIssueMethod;
import com.example.shopping.domain.benefit.entity.CouponMemberTarget;
import com.example.shopping.domain.benefit.entity.CouponTargetType;
import com.example.shopping.domain.benefit.entity.CouponType;

/**
 * 받을 수 있는 쿠폰(#256). 쿠폰 코드는 보내지 않는다.
 *
 * @param id                쿠폰 ID. 받기(POST /api/v1/me/coupons/{couponId}/download)의 couponId
 * @param name              쿠폰 이름
 * @param discountType      할인 방식. RATE(정률 %), AMOUNT(정액 원)
 * @param discountValue     할인 값. RATE면 %, AMOUNT면 원
 * @param maxDiscountAmount 최대 할인 금액(원). 없으면 null
 * @param minOrderAmount    최소 주문 금액(원, 할인 전). 상품 쿠폰은 그 주문 상품 금액, 주문 쿠폰은 대상 상품 금액 합계
 * @param expiresAt         지금 받으면 이 시각까지 쓸 수 있다
 * @param issueMethod       받는 방법. AUTOMATIC(이미 자동으로 받음), DOWNLOAD(받기 버튼), CODE(코드를 입력해야 받음),
 *                          ADMIN(관리자가 발급해 이미 받음)
 * @param acquired          이미 받았는지
 * @param notice            안내 문구. 없으면 빈 문자열
 * @param couponType        쿠폰 종류(#283). PRODUCT(상품 쿠폰, 주문 상품마다 한 장), ORDER(주문 쿠폰, 주문 한 건에 한 장)
 * @param targetType        쓸 수 있는 상품(#283). ALL(모든 상품), PRODUCTS(productIds), CATEGORIES(categoryIds와 하위 카테고리)
 * @param memberTarget      받고 쓸 수 있는 회원(#283). ALL(모든 회원), BUSINESS(사업자 회원), PERSONAL(사업자 회원이 아닌 회원)
 * @param productIds        쓸 수 있는 상품 ID. targetType이 PRODUCTS가 아니면 빈 배열
 * @param categoryIds       쓸 수 있는 카테고리 ID. targetType이 CATEGORIES가 아니면 빈 배열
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
		String notice,
		CouponType couponType,
		CouponTargetType targetType,
		CouponMemberTarget memberTarget,
		List<Long> productIds,
		List<Long> categoryIds) {

	public static CouponOfferResponse of(Coupon coupon, boolean acquired, LocalDateTime now) {
		return new CouponOfferResponse(coupon.getId(), coupon.getName(), coupon.getBenefitType(),
				coupon.getBenefitValue(), coupon.getMaxDiscountAmount(), coupon.getMinimumOrderAmount(),
				coupon.expiresAtFor(now), coupon.getIssueMethod(), acquired, coupon.getNotice(), coupon.getCouponType(),
				coupon.getTargetType(), coupon.getMemberTarget(), coupon.sortedProductIds(), coupon.sortedCategoryIds());
	}
}
