package com.example.shopping.domain.benefit.entity;

/** 관리자 쿠폰의 지금 상태(#256). 저장하지 않고 중지 여부와 기간으로 계산한다. */
public enum CouponStatus {
	/** 진행 중(발급·사용 가능) */
	ACTIVE,
	/** 시작 전 */
	SCHEDULED,
	/** 관리자가 중지함 */
	PAUSED,
	/** 종료일이 지남 */
	ENDED
}
