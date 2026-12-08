package com.example.shopping.domain.upload.entity;

/** 고객이 올린 이미지를 어디에 붙였는지 */
public enum CustomerUploadUsage {
	/** 사진 리뷰(1-4) */
	REVIEW,
	/** 취소·반품·교환 신청 첨부(1-3) */
	CLAIM
}
