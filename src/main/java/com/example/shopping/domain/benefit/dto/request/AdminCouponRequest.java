package com.example.shopping.domain.benefit.dto.request;

import java.time.LocalDate;
import java.util.Locale;

import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponBenefitType;
import com.example.shopping.domain.benefit.entity.CouponIssueMethod;
import com.example.shopping.domain.benefit.entity.CouponValidityMode;
import com.example.shopping.domain.order.entity.Order;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 쿠폰 등록·전체 수정(#256). 모든 상품에, 모든 회원이 쓰는 쿠폰이고 주문 한 건에 한 장만 쓴다.
 * 상품·카테고리 지정, 사업자·개인 회원 지정, 다른 할인과 함께 쓰기 설정은 없다.
 *
 * @param name               쿠폰 이름(회원에게 보인다)
 * @param code               쿠폰 코드. 영문·숫자·-·_, 대소문자를 가리지 않고 대문자로 저장한다. 모든 쿠폰에서 겹치면 안 된다
 *                           (발급 방법이 CODE면 회원이 이 코드를 입력해 등록한다)
 * @param benefitType        할인 방식. RATE(정률, 상품 금액의 %), AMOUNT(정액, 원)
 * @param benefitValue       할인 값. RATE면 1~100(%), AMOUNT면 원
 * @param maxDiscountAmount  최대 할인 금액(원). 없으면 null(상품 금액까지 할인)
 * @param minimumOrderAmount 최소 주문 금액(원). 상품 금액 합계가 이 값 이상일 때만 쓴다. 0이면 제한 없음
 * @param issueMethod        받는 방법. AUTOMATIC(회원이 내 쿠폰·받을 수 있는 쿠폰을 열면 자동 발급), DOWNLOAD(받을 수 있는 쿠폰에서 받기),
 *                           CODE(코드 입력)
 * @param issueLimit         발급할 수 있는 최대 수. 제한이 없으면 null. 이미 발급한 수보다 작게 바꾸면 더 발급하지 않는다
 * @param validityMode       유효기간 기준. PERIOD(종료일 endsAt까지), ISSUE_DAYS(발급일부터 validityDays일까지)
 * @param validityDays       발급일 기준 유효기간(일). validityMode가 ISSUE_DAYS일 때만 쓰고 그 밖에는 null
 * @param startsAt           발급 시작일
 * @param endsAt             발급 종료일. PERIOD 쿠폰은 이날 23:59:59까지 쓸 수 있다
 * @param paused             중지 여부. true면 발급하지 않고 이미 받은 쿠폰도 쓸 수 없다. 보내지 않거나 null이면 false
 * @param notice             안내 문구(관리자 메모 겸 고객 안내). 없으면 null이나 빈 문자열
 */
public record AdminCouponRequest(
		@NotBlank(message = "쿠폰 이름을 입력해 주세요.")
		@Size(max = 100, message = "쿠폰 이름은 100자 이하로 입력해 주세요.")
		String name,

		@NotBlank(message = "쿠폰 코드를 입력해 주세요.")
		@Size(max = 50, message = "쿠폰 코드는 50자 이하로 입력해 주세요.")
		@Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "쿠폰 코드는 영문·숫자·-·_로 입력해 주세요.")
		String code,

		@NotNull(message = "할인 방식을 골라 주세요.")
		CouponBenefitType benefitType,

		@NotNull(message = "할인 값을 입력해 주세요.")
		@Positive(message = "할인 값은 1 이상이어야 합니다.")
		@Max(value = Order.MAX_TOTAL_AMOUNT, message = "할인 값이 너무 큽니다.")
		Long benefitValue,

		@Positive(message = "최대 할인 금액은 1원 이상이어야 합니다. 제한이 없으면 비워 주세요.")
		@Max(value = Order.MAX_TOTAL_AMOUNT, message = "최대 할인 금액이 너무 큽니다.")
		Long maxDiscountAmount,

		@NotNull(message = "최소 주문 금액을 입력해 주세요.")
		@PositiveOrZero(message = "최소 주문 금액은 0원 이상이어야 합니다.")
		@Max(value = Order.MAX_TOTAL_AMOUNT, message = "최소 주문 금액이 너무 큽니다.")
		Long minimumOrderAmount,

		@NotNull(message = "발급 방법을 골라 주세요.")
		CouponIssueMethod issueMethod,

		@Positive(message = "발급 수량은 1장 이상이어야 합니다. 제한이 없으면 비워 주세요.")
		@Max(value = 100_000_000, message = "발급 수량은 1억 장 이하로 입력해 주세요.")
		Integer issueLimit,

		@NotNull(message = "유효기간 기준을 골라 주세요.")
		CouponValidityMode validityMode,

		@Positive(message = "유효기간은 1일 이상이어야 합니다.")
		@Max(value = 3650, message = "유효기간은 3,650일 이하로 입력해 주세요.")
		Integer validityDays,

		@NotNull(message = "시작일을 입력해 주세요.")
		LocalDate startsAt,

		@NotNull(message = "종료일을 입력해 주세요.")
		LocalDate endsAt,

		Boolean paused,

		@Size(max = 1000, message = "안내 문구는 1,000자 이하로 입력해 주세요.")
		String notice) {

	public Coupon.Fields toFields() {
		return new Coupon.Fields(name.strip(), normalizeCode(code), benefitType, benefitValue, maxDiscountAmount,
				minimumOrderAmount, issueMethod, issueLimit, validityMode,
				validityMode == CouponValidityMode.ISSUE_DAYS ? validityDays : null, startsAt, endsAt,
				Boolean.TRUE.equals(paused), notice == null ? "" : notice.strip());
	}

	/** 코드는 대소문자를 가리지 않도록 앞뒤 공백을 빼고 대문자로 맞춘다. */
	public static String normalizeCode(String code) {
		return code.strip().toUpperCase(Locale.ROOT);
	}
}
