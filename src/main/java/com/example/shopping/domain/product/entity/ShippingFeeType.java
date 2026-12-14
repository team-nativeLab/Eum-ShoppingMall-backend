package com.example.shopping.domain.product.entity;

/**
 * 상품별 배송비 방식(#283). 쇼핑몰 공통 정책을 따르거나 상품마다 따로 정한다.
 * 따로 정한 상품(FIXED·CONDITIONAL_FREE)은 같은 상품의 옵션을 묶어 상품마다 한 번 받는다.
 */
public enum ShippingFeeType {
	/** 쇼핑몰 기본 배송비 정책(GET /api/v1/shipping-policy). 이 방식 상품끼리 금액을 합쳐 무료배송 기준을 본다. */
	DEFAULT,
	/** 무료배송 */
	FREE,
	/** 고정 배송비(shippingFee). 금액과 관계없이 받는다. */
	FIXED,
	/** 조건부 무료. 이 상품 금액이 freeShippingThreshold 이상이면 무료, 아니면 shippingFee */
	CONDITIONAL_FREE
}
