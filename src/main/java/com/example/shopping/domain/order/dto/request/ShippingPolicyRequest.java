package com.example.shopping.domain.order.dto.request;

import com.example.shopping.domain.order.entity.Order;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 쇼핑몰 공통 배송비 정책 저장(모든 상품에 같다). 상품별 배송비와 할인 설정은 없다.
 * 제주·도서산간 추가 배송비와 반품·교환 배송비(#254)는 보내지 않거나 null이면 그대로 둔다(예전 화면이 두 값만 보내도 지워지지 않게).
 *
 * @param shippingFee           배송비(원). 0이면 항상 무료배송
 * @param freeShippingThreshold 상품 금액이 이 값 이상이면 무료배송(원). 비우면 금액과 관계없이 배송비를 받는다.
 * @param remoteAreaFeeEnabled  제주·도서산간 추가 배송비를 받을지. null이면 그대로
 * @param jejuExtraFee          제주 추가 배송비(원, 우편번호 63000~63644). null이면 그대로
 * @param islandExtraFee        도서산간 추가 배송비(원). null이면 그대로
 * @param islandZipRanges       도서산간 우편번호 범위. 쉼표·줄바꿈으로 구분(예: 40200-40240, 23100). 택배사가 주는 도서산간 우편번호
 *                              목록을 넣는다. 빈 문자열이면 도서산간이 없고, null이면 그대로
 * @param returnShippingFee     반품 배송비(원). 고객 사유 반품에서 환불 금액에서 뺀다. null이면 그대로
 * @param exchangeShippingFee   교환 배송비(원). 고객 사유 교환에서 받는다. null이면 그대로
 * @param combineReturnShipping 여러 상품을 한 번에 반품하면 반품 배송비를 한 번만 받을지. null이면 그대로
 */
public record ShippingPolicyRequest(
		@NotNull(message = "배송비를 입력해 주세요.")
		@PositiveOrZero(message = "배송비는 0원 이상이어야 합니다.")
		@Max(value = 1_000_000, message = "배송비는 100만 원 이하로 입력해 주세요.")
		Long shippingFee,

		@Positive(message = "무료배송 기준 금액은 1원 이상이어야 합니다.")
		@Max(value = Order.MAX_TOTAL_AMOUNT, message = "무료배송 기준 금액이 너무 큽니다.")
		Long freeShippingThreshold,

		Boolean remoteAreaFeeEnabled,

		@PositiveOrZero(message = "제주 추가 배송비는 0원 이상이어야 합니다.")
		@Max(value = 1_000_000, message = "제주 추가 배송비는 100만 원 이하로 입력해 주세요.")
		Long jejuExtraFee,

		@PositiveOrZero(message = "도서산간 추가 배송비는 0원 이상이어야 합니다.")
		@Max(value = 1_000_000, message = "도서산간 추가 배송비는 100만 원 이하로 입력해 주세요.")
		Long islandExtraFee,

		@Size(max = 4000, message = "도서산간 우편번호 범위는 4,000자 이하로 입력해 주세요.")
		@Pattern(regexp = "^[0-9,\\-\\s]*$", message = "우편번호 범위는 숫자 다섯 자리와 -, 쉼표로 입력해 주세요(예: 40200-40240, 23100).")
		String islandZipRanges,

		@PositiveOrZero(message = "반품 배송비는 0원 이상이어야 합니다.")
		@Max(value = 1_000_000, message = "반품 배송비는 100만 원 이하로 입력해 주세요.")
		Long returnShippingFee,

		@PositiveOrZero(message = "교환 배송비는 0원 이상이어야 합니다.")
		@Max(value = 1_000_000, message = "교환 배송비는 100만 원 이하로 입력해 주세요.")
		Long exchangeShippingFee,

		Boolean combineReturnShipping) {
}
