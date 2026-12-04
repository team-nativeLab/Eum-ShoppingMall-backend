package com.example.shopping.domain.order.entity;

/** 추가 배송비를 받는 지역(#254) */
public enum RemoteArea {
	/** 추가 배송비 없음 */
	NONE,
	/** 제주(우편번호 63000~63644) */
	JEJU,
	/** 도서산간(관리자가 등록한 우편번호 범위) */
	ISLAND
}
