package com.example.shopping.domain.benefit.entity;

/** 쿠폰 종류(#283). 한 주문에 상품 쿠폰은 주문 상품마다 한 장, 주문 쿠폰은 한 장 쓴다. */
public enum CouponType {
	/** 상품 쿠폰. 주문 상품 한 줄(옵션 하나의 금액 × 수량)에 적용 */
	PRODUCT,
	/** 주문 쿠폰(장바구니 쿠폰). 적용 대상 상품 금액의 합계에 적용 */
	ORDER
}
