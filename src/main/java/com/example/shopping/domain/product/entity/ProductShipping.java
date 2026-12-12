package com.example.shopping.domain.product.entity;

/**
 * 주문·장바구니 배송비 계산에 쓰는 상품별 배송비 설정(#283)
 *
 * @param productId             상품 ID. 같은 상품의 옵션을 묶는 기준이다
 * @param type                  배송비 방식
 * @param fee                   상품별 배송비(원). FIXED·CONDITIONAL_FREE가 아니면 null
 * @param freeShippingThreshold 조건부 무료 기준(원). CONDITIONAL_FREE가 아니면 null
 */
public record ProductShipping(Long productId, ShippingFeeType type, Long fee, Long freeShippingThreshold) {

	public static ProductShipping of(Product product) {
		ShippingFeeType type = product.getShippingFeeType() == null ? ShippingFeeType.DEFAULT
				: product.getShippingFeeType();
		return new ProductShipping(product.getId(), type, product.getShippingFee(), product.getFreeShippingThreshold());
	}
}
