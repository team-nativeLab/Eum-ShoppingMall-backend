package com.example.shopping.domain.product.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.product.entity.ProductReviewReport;
import com.example.shopping.domain.product.entity.ReviewReportReason;
import com.example.shopping.domain.product.entity.ReviewReportStatus;

/**
 * 접수한 리뷰 신고(1-2)
 *
 * @param id        신고 ID
 * @param reviewId  신고한 리뷰 ID
 * @param reason    신고 사유
 * @param detail    자세한 내용. 없으면 null
 * @param status    처리 상태. 신고 직후에는 RECEIVED(접수)
 * @param createdAt 신고 시각
 */
public record ReviewReportResponse(
		Long id,
		Long reviewId,
		ReviewReportReason reason,
		String detail,
		ReviewReportStatus status,
		LocalDateTime createdAt) {

	public static ReviewReportResponse from(ProductReviewReport report) {
		return new ReviewReportResponse(report.getId(), report.getReviewId(), report.getReason(), report.getDetail(),
				report.getStatus(), report.getCreatedAt());
	}
}
