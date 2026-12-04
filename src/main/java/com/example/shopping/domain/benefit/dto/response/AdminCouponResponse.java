package com.example.shopping.domain.benefit.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponBenefitType;
import com.example.shopping.domain.benefit.entity.CouponIssueMethod;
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
 * @param minimumOrderAmount 최소 주문 금액(원). 0이면 제한 없음
 * @param issueMethod        받는 방법. AUTOMATIC(자동 발급), DOWNLOAD(받기), CODE(코드 입력)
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
		LocalDateTime updatedAt) {

	public static AdminCouponResponse of(Coupon coupon, long usedCount, LocalDate today) {
		return new AdminCouponResponse(coupon.getId(), coupon.getName(), coupon.getCode(), coupon.getBenefitType(),
				coupon.getBenefitValue(), coupon.getMaxDiscountAmount(), coupon.getMinimumOrderAmount(),
				coupon.getIssueMethod(), coupon.getIssueLimit(), coupon.getValidityMode(), coupon.getValidityDays(),
				coupon.getStartsAt(), coupon.getEndsAt(), coupon.statusOn(today), coupon.getIssuedCount(), usedCount,
				coupon.getNotice(), coupon.getCreatedAt(), coupon.getUpdatedAt());
	}
}
