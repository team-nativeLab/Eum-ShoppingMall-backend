package com.example.shopping.domain.upload.entity;

/** 고객이 올린 이미지의 용도이자 붙인 곳. 올릴 때 정한 용도(purpose)에만 붙일 수 있다(#286). */
public enum CustomerUploadUsage {
	/** 사진 리뷰(1-4). 누구나 볼 수 있는 공개 주소로 저장한다. */
	REVIEW,
	/** 취소·반품·교환 신청 첨부(1-3). 비공개로 저장하고 신청한 회원과 관리자에게 임시 주소로만 보여 준다(#286). */
	CLAIM
}
