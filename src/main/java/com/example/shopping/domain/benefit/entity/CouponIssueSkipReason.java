package com.example.shopping.domain.benefit.entity;

/** 관리자 발급에서 건너뛴 까닭(#283) */
public enum CouponIssueSkipReason {
	/** 이미 받은 회원 */
	ALREADY_ISSUED,
	/** 없는 회원 */
	MEMBER_NOT_FOUND,
	/** 정지·탈퇴한 회원 */
	MEMBER_NOT_ACTIVE,
	/** 쿠폰의 회원 유형(사업자·개인)이 맞지 않는 회원 */
	MEMBER_TARGET_MISMATCH,
	/** 발급 수량이 다 찼다 */
	LIMIT_REACHED
}
