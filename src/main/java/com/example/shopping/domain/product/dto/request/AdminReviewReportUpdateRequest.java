package com.example.shopping.domain.product.dto.request;

import com.example.shopping.domain.product.entity.ReviewReportStatus;

import jakarta.validation.constraints.Size;

/**
 * 리뷰 신고 처리(1-2). 보낸 항목만 바꾼다.
 *
 * @param status    처리 상태. RECEIVED(접수), RESOLVED(처리 완료), REJECTED(반려). RESOLVED·REJECTED로 바꾸면 처리 시각과 관리자를 남기고,
 *                  RECEIVED로 되돌리면 지운다. 신고 처리 상태만 바꾸며 리뷰를 숨기지는 않는다(숨기기는 PATCH /api/v1/admin/reviews/{reviewId}).
 * @param adminMemo 고객에게 보이지 않는 처리 메모(2,000자 이하). 빈 문자열이면 지운다.
 */
public record AdminReviewReportUpdateRequest(
		ReviewReportStatus status,

		@Size(max = 2000, message = "메모는 2,000자 이하여야 합니다.")
		String adminMemo) {
}
