package com.example.shopping.domain.product.entity;

/**
 * 리뷰 신고 처리 상태(1-2). API에는 이름 그대로 주고받는다.
 * RECEIVED(접수, 신고 직후), RESOLVED(처리 완료, 신고를 받아들였다), REJECTED(반려, 신고 사유에 해당하지 않는다)
 */
public enum ReviewReportStatus {
	RECEIVED, RESOLVED, REJECTED
}
