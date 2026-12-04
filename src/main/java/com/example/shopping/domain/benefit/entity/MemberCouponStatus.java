package com.example.shopping.domain.benefit.entity;

/** 회원이 받은 쿠폰의 상태(#256) */
public enum MemberCouponStatus {
	/** 지금 주문에 쓸 수 있음 */
	AVAILABLE,
	/** 관리자가 쿠폰을 중지해 지금은 쓸 수 없음(다시 진행하면 쓸 수 있다) */
	PAUSED,
	/** 주문에 씀 */
	USED,
	/** 유효기간이 지남 */
	EXPIRED
}
