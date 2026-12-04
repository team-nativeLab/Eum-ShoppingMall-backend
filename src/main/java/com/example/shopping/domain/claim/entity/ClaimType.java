package com.example.shopping.domain.claim.entity;

/** 신청 유형(#258) */
public enum ClaimType {
	/** 취소. 배송 전 주문 전체를 취소한다. */
	CANCEL,
	/** 반품. 받은 상품을 돌려보내고 환불받는다. */
	RETURN,
	/** 교환. 받은 상품을 돌려보내고 같은 상품을 다시 받는다. */
	EXCHANGE
}
