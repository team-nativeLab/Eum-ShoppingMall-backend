package com.example.shopping.domain.claim.entity;

/** 반품 환불 진행 상태(#258). 환불을 시작하기 전에는 null이다. */
public enum ClaimRefundStatus {
	/** PG에 부분 취소를 요청했고 결과를 확인하는 중. 보정 작업이 마무리한다. */
	REQUESTED,
	/** 환불을 마쳤다. */
	DONE
}
