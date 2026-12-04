package com.example.shopping.domain.benefit.entity;

/** 쿠폰을 받는 방법(#256) */
public enum CouponIssueMethod {
	/** 회원이 내 쿠폰을 열면 자동으로 발급 */
	AUTOMATIC,
	/** 받을 수 있는 쿠폰에서 직접 받기 */
	DOWNLOAD,
	/** 쿠폰 코드를 입력해 등록 */
	CODE
}
