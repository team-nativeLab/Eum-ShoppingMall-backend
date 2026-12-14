package com.example.shopping.domain.benefit.entity;

/** 쿠폰을 쓸 수 있는 상품(#283) */
public enum CouponTargetType {
	/** 모든 상품 */
	ALL,
	/** 고른 상품(productIds)만 */
	PRODUCTS,
	/** 고른 카테고리(categoryIds)와 그 하위 카테고리의 상품만 */
	CATEGORIES
}
