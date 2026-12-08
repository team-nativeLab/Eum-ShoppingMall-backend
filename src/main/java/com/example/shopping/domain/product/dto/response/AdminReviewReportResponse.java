package com.example.shopping.domain.product.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.product.entity.ProductReview;
import com.example.shopping.domain.product.entity.ProductReviewReport;
import com.example.shopping.domain.product.entity.ReviewReportReason;
import com.example.shopping.domain.product.entity.ReviewReportStatus;

/**
 * 관리자 리뷰 신고(1-2). 신고한 회원은 ID·이름으로 보여 준다(개인정보 조회로 감사 로그에 남는다).
 *
 * @param id             신고 ID
 * @param reviewId       신고한 리뷰 ID
 * @param productId      리뷰의 상품 ID
 * @param productName    상품명. 상품을 찾을 수 없으면 null
 * @param reviewAuthorId 리뷰 작성자 회원 ID
 * @param reviewContent  신고 당시 리뷰 내용
 * @param reviewVisible  리뷰가 지금 고객에게 보이는지. 작성자가 리뷰를 지웠으면 null
 * @param reviewDeleted  작성자가 리뷰를 지웠는지
 * @param reporterId     신고한 회원 ID
 * @param reporterName   신고한 회원 이름. 찾을 수 없으면 null
 * @param reason         신고 사유
 * @param detail         자세한 내용. 없으면 null
 * @param status         처리 상태(RECEIVED, RESOLVED, REJECTED)
 * @param adminMemo      처리 메모. 없으면 null
 * @param createdAt      신고 시각
 * @param handledAt      처리 완료·반려 시각. 접수 상태면 null
 * @param handledBy      처리한 관리자 회원 ID. 접수 상태면 null
 */
public record AdminReviewReportResponse(
		Long id,
		Long reviewId,
		Long productId,
		String productName,
		Long reviewAuthorId,
		String reviewContent,
		Boolean reviewVisible,
		boolean reviewDeleted,
		Long reporterId,
		String reporterName,
		ReviewReportReason reason,
		String detail,
		ReviewReportStatus status,
		String adminMemo,
		LocalDateTime createdAt,
		LocalDateTime handledAt,
		Long handledBy) {

	/**
	 * @param review       신고한 리뷰. 지워졌으면 null
	 * @param productName  상품명. 찾을 수 없으면 null
	 * @param reporterName 신고한 회원 이름. 찾을 수 없으면 null
	 */
	public static AdminReviewReportResponse of(ProductReviewReport report, ProductReview review, String productName,
			String reporterName) {
		return new AdminReviewReportResponse(report.getId(), report.getReviewId(), report.getProductId(), productName,
				report.getReviewAuthorId(), report.getReviewContent(), review == null ? null : review.isVisible(),
				review == null, report.getReporterId(), reporterName, report.getReason(), report.getDetail(),
				report.getStatus(), report.getAdminMemo(), report.getCreatedAt(), report.getHandledAt(),
				report.getHandledBy());
	}
}
