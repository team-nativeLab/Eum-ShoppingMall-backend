package com.example.shopping.domain.benefit.dto.request;

import java.util.List;

import com.example.shopping.domain.benefit.entity.BusinessDiscountScope;
import com.example.shopping.domain.benefit.entity.CouponBenefitType;
import com.example.shopping.domain.order.entity.Order;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 쇼핑몰 공통 할인 설정 변경(#283). 두 할인을 모두 보낸다. 켠 할인의 값이 0이거나, 카테고리 지정인데 카테고리가 없으면
 * 400(DISCOUNT_POLICY_INVALID), 없는 카테고리는 404(CATEGORY_NOT_FOUND)
 *
 * @param business      사업자 회원 할인
 * @param firstPurchase 첫 구매 할인
 */
public record DiscountPolicyRequest(
		@NotNull(message = "사업자 회원 할인 설정을 보내 주세요.")
		@Valid
		Business business,

		@NotNull(message = "첫 구매 할인 설정을 보내 주세요.")
		@Valid
		FirstPurchase firstPurchase) {

	/**
	 * 사업자 회원 할인. 승인한 사업자 회원(회원의 business.status가 APPROVED)의 주문에 자동으로 적용한다.
	 *
	 * @param enabled        켜기
	 * @param rate           할인율(%, 0~100). 켜면 1 이상
	 * @param scope          적용 상품. ALL(모든 상품), CATEGORIES(categoryIds의 카테고리와 하위 카테고리 상품)
	 * @param categoryIds    적용 카테고리(100개까지). scope가 CATEGORIES일 때만 쓴다
	 * @param couponStacking 쿠폰을 쓴 주문에도 함께 할인하는지. false면 쿠폰을 쓰면 사업자 회원 할인을 하지 않는다
	 */
	@Schema(name = "BusinessDiscountRequest")
	public record Business(
			@NotNull(message = "사업자 회원 할인 사용 여부를 골라 주세요.")
			Boolean enabled,

			@NotNull(message = "사업자 회원 할인율을 입력해 주세요.")
			@Min(value = 0, message = "할인율은 0% 이상이어야 합니다.")
			@Max(value = 100, message = "할인율은 100% 이하로 입력해 주세요.")
			Integer rate,

			@NotNull(message = "사업자 회원 할인 적용 상품을 골라 주세요.")
			BusinessDiscountScope scope,

			@Size(max = 100, message = "카테고리는 100개까지 고를 수 있습니다.")
			List<@NotNull(message = "카테고리를 확인해 주세요.") @Positive(message = "카테고리를 확인해 주세요.") Long> categoryIds,

			@NotNull(message = "쿠폰과 함께 할인할지 골라 주세요.")
			Boolean couponStacking) {
	}

	/**
	 * 첫 구매 할인. 결제를 마친 주문(취소·만료 제외)이 없는 회원의 주문에 자동으로 적용한다.
	 *
	 * @param enabled            켜기
	 * @param benefitType        할인 방식. RATE(정률, %), AMOUNT(정액, 원)
	 * @param benefitValue       할인 값. RATE면 0~100(%), AMOUNT면 원. 켜면 1 이상
	 * @param maxDiscountAmount  최대 할인 금액(원). 없으면 null
	 * @param minimumOrderAmount 최소 상품 금액(원, 할인 전). 0이면 제한 없음
	 * @param couponStacking     쿠폰을 쓴 주문에도 함께 할인하는지. false면 쿠폰을 쓰면 첫 구매 할인을 하지 않는다
	 */
	@Schema(name = "FirstPurchaseDiscountRequest")
	public record FirstPurchase(
			@NotNull(message = "첫 구매 할인 사용 여부를 골라 주세요.")
			Boolean enabled,

			@NotNull(message = "첫 구매 할인 방식을 골라 주세요.")
			CouponBenefitType benefitType,

			@NotNull(message = "첫 구매 할인 값을 입력해 주세요.")
			@PositiveOrZero(message = "할인 값은 0 이상이어야 합니다.")
			@Max(value = Order.MAX_TOTAL_AMOUNT, message = "할인 값이 너무 큽니다.")
			Long benefitValue,

			@Positive(message = "최대 할인 금액은 1원 이상이어야 합니다. 제한이 없으면 비워 주세요.")
			@Max(value = Order.MAX_TOTAL_AMOUNT, message = "최대 할인 금액이 너무 큽니다.")
			Long maxDiscountAmount,

			@NotNull(message = "최소 주문 금액을 입력해 주세요.")
			@PositiveOrZero(message = "최소 주문 금액은 0원 이상이어야 합니다.")
			@Max(value = Order.MAX_TOTAL_AMOUNT, message = "최소 주문 금액이 너무 큽니다.")
			Long minimumOrderAmount,

			@NotNull(message = "쿠폰과 함께 할인할지 골라 주세요.")
			Boolean couponStacking) {
	}
}
