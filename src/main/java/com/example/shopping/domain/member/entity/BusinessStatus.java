package com.example.shopping.domain.member.entity;

/** 사업자 회원 신청 상태(#283). 승인(APPROVED)한 회원에게만 사업자 회원 할인을 적용한다. */
public enum BusinessStatus {
	/** 신청해 관리자 확인을 기다림 */
	PENDING,
	/** 관리자가 승인함 */
	APPROVED,
	/** 관리자가 반려함. 사유는 businessRejectReason */
	REJECTED
}
