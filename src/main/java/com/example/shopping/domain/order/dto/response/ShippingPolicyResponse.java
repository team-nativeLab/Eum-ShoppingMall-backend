package com.example.shopping.domain.order.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.order.entity.ShippingPolicy;

/**
 * 쇼핑몰 공통 배송비 정책(모든 상품에 같다). 무료배송 기준은 주문 한 건의 상품 금액 합계다.
 *
 * @param shippingFee           배송비(원)
 * @param freeShippingThreshold 상품 금액이 이 값 이상이면 무료배송(원). null이면 금액과 관계없이 배송비를 받는다.
 * @param remoteAreaFeeEnabled  제주·도서산간 추가 배송비를 받는지(#254). 무료배송이어도 받는다.
 * @param jejuExtraFee          제주 추가 배송비(원, 우편번호 63000~63644)
 * @param islandExtraFee        도서산간 추가 배송비(원)
 * @param islandZipRanges       도서산간 우편번호 범위(쉼표로 구분, 예: 40200-40240,23100). 없으면 빈 문자열
 * @param returnShippingFee     반품 배송비(원). 고객 사유 반품일 때 환불 금액에서 뺀다.
 * @param exchangeShippingFee   교환 배송비(원). 고객 사유 교환일 때 받는다.
 * @param combineReturnShipping 여러 상품을 한 번에 반품하면 반품 배송비를 한 번만 받는지
 * @param updatedAt             관리자가 마지막으로 바꾼 시각. 아직 기본값이면 null
 */
public record ShippingPolicyResponse(long shippingFee, Long freeShippingThreshold, boolean remoteAreaFeeEnabled,
		long jejuExtraFee, long islandExtraFee, String islandZipRanges, long returnShippingFee,
		long exchangeShippingFee, boolean combineReturnShipping, LocalDateTime updatedAt) {

	public static ShippingPolicyResponse from(ShippingPolicy policy) {
		return new ShippingPolicyResponse(policy.getShippingFee(), policy.getFreeShippingThreshold(),
				policy.isRemoteAreaFeeEnabled(), policy.getJejuExtraFee(), policy.getIslandExtraFee(),
				policy.getIslandZipRanges(), policy.getReturnShippingFee(), policy.getExchangeShippingFee(),
				policy.isCombineReturnShipping(), policy.getUpdatedAt());
	}
}
