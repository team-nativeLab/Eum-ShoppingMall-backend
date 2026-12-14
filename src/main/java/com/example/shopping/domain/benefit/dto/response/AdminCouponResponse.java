package com.example.shopping.domain.benefit.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponBenefitType;
import com.example.shopping.domain.benefit.entity.CouponIssueMethod;
import com.example.shopping.domain.benefit.entity.CouponMemberTarget;
import com.example.shopping.domain.benefit.entity.CouponTargetType;
import com.example.shopping.domain.benefit.entity.CouponType;
import com.example.shopping.domain.benefit.entity.CouponStatus;
import com.example.shopping.domain.benefit.entity.CouponValidityMode;

/**
 * 관리자 쿠폰(#256)
 *
 * @param id                 쿠폰 ID
 * @param name               쿠폰 이름
 * @param code               쿠폰 코드(대문자)
 * @param benefitType        할인 방식. RATE(정률 %), AMOUNT(정액 원)
 * @param benefitValue       할인 값. RATE면 %, AMOUNT면 원
 * @param maxDiscountAmount  최대 할인 금액(원). 없으면 null
 * @param minimumOrderAmount 최소 주문 금액(원, 할인 전). 상품 쿠폰은 그 주문 상품 금액, 주문 쿠폰은 대상 상품 금액 합계. 0이면 제한 없음
 * @param issueMethod        받는 방법. AUTOMATIC(자동 발급), DOWNLOAD(받기), CODE(코드 입력), ADMIN(관리자가 고른 회원에게 발급)
 * @param issueLimit         발급할 수 있는 최대 수. 제한이 없으면 null
 * @param validityMode       유효기간 기준. PERIOD(종료일까지), ISSUE_DAYS(발급일부터 validityDays일)
 * @param validityDays       발급일 기준 유효기간(일). ISSUE_DAYS가 아니면 null
 * @param startsAt           발급 시작일
 * @param endsAt             발급 종료일
 * @param status             지금 상태(기간과 중지 여부로 서버가 계산). ACTIVE(진행 중), SCHEDULED(시작 전), PAUSED(중지),
 *                           ENDED(종료). 중지·재개는 수정 요청의 paused로 한다
 * @param issuedCount        발급한 수
 * @param usedCount          주문에 쓴 수(결제 전 만료·취소된 주문의 쿠폰은 돌려받아 빠진다)
 * @param notice             안내 문구
 * @param createdAt          등록 시각
 * @param updatedAt          마지막 수정 시각
 * @param couponType         쿠폰 종류(#283). PRODUCT(상품 쿠폰), ORDER(주문 쿠폰)
 * @param targetType         쓸 수 있는 상품(#283). ALL(모든 상품), PRODUCTS(productIds), CATEGORIES(categoryIds와 하위 카테고리)
 * @param memberTarget       받고 쓸 수 있는 회원(#283). ALL(모든 회원), BUSINESS(사업자 회원), PERSONAL(사업자 회원이 아닌 회원)
 * @param productIds         쓸 수 있는 상품 ID(작은 것부터). targetType이 PRODUCTS가 아니면 빈 배열
 * @param categoryIds        쓸 수 있는 카테고리 ID(작은 것부터). targetType이 CATEGORIES가 아니면 빈 배열
 */
public record AdminCouponResponse(
		Long id,
		String name,
		String code,
		CouponBenefitType benefitType,
		long benefitValue,
		Long maxDiscountAmount,
		long minimumOrderAmount,
		CouponIssueMethod issueMethod,
		Integer issueLimit,
		CouponValidityMode validityMode,
		Integer validityDays,
		LocalDate startsAt,
		LocalDate endsAt,
		CouponStatus status,
		int issuedCount,
		long usedCount,
		String notice,
		LocalDateTime createdAt,
		LocalDateTime updatedAt,
		CouponType couponType,
		CouponTargetType targetType,
		CouponMemberTarget memberTarget,
		List<Long> productIds,
		List<Long> categoryIds) {

	public static AdminCouponResponse of(Coupon coupon, long usedCount, LocalDate today) {
		return new AdminCouponResponse(coupon.getId(), coupon.getName(), coupon.getCode(), coupon.getBenefitType(),
				coupon.getBenefitValue(), coupon.getMaxDiscountAmount(), coupon.getMinimumOrderAmount(),
				coupon.getIssueMethod(), coupon.getIssueLimit(), coupon.getValidityMode(), coupon.getValidityDays(),
				coupon.getStartsAt(), coupon.getEndsAt(), coupon.statusOn(today), coupon.getIssuedCount(), usedCount,
				coupon.getNotice(), coupon.getCreatedAt(), coupon.getUpdatedAt(), coupon.getCouponType(),
				coupon.getTargetType(), coupon.getMemberTarget(), coupon.sortedProductIds(), coupon.sortedCategoryIds());
	}
}
