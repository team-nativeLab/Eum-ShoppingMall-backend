package com.example.shopping.domain.benefit.entity;

/** 발급한 쿠폰의 유효기간 기준(#256) */
public enum CouponValidityMode {
	/** 쿠폰 종료일까지 */
	PERIOD,
	/** 발급일부터 정한 일수까지 */
	ISSUE_DAYS
}
