package com.example.shopping.domain.product.entity;

import java.time.LocalDateTime;

import org.springframework.util.StringUtils;

import com.example.shopping.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 리뷰 신고(1-2). 회원 한 명이 리뷰 하나를 한 번만 신고한다(review_id, reporter_id 유니크).
 * 신고한 뒤 작성자가 리뷰를 고치거나 지워도 관리자가 신고 당시 내용을 볼 수 있게 리뷰 내용을 함께 남긴다.
 */
@Entity
@Table(name = "product_review_report", uniqueConstraints = @UniqueConstraint(
		name = "uk_product_review_report_review_reporter", columnNames = { "review_id", "reporter_id" }))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductReviewReport extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "review_id", nullable = false)
	private Long reviewId;

	@Column(name = "product_id", nullable = false)
	private Long productId;

	@Column(name = "reporter_id", nullable = false)
	private Long reporterId;

	// 신고 당시 리뷰 작성자와 내용
	@Column(name = "review_author_id", nullable = false)
	private Long reviewAuthorId;

	@Column(name = "review_content", nullable = false, columnDefinition = "TEXT")
	private String reviewContent;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private ReviewReportReason reason;

	@Column(length = 500)
	private String detail;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private ReviewReportStatus status = ReviewReportStatus.RECEIVED;

	// 고객에게 보이지 않는 처리 메모
	@Column(name = "admin_memo", length = 2000)
	private String adminMemo;

	// 처리 완료·반려한 시각과 관리자. 접수 상태면 null
	@Column(name = "handled_at")
	private LocalDateTime handledAt;

	@Column(name = "handled_by")
	private Long handledBy;

	public static ProductReviewReport create(ProductReview review, Long reporterId, ReviewReportReason reason,
			String detail) {
		ProductReviewReport report = new ProductReviewReport();
		report.reviewId = review.getId();
		report.productId = review.getProduct().getId();
		report.reporterId = reporterId;
		report.reviewAuthorId = review.getMemberId();
		report.reviewContent = review.getContent();
		report.reason = reason;
		report.detail = StringUtils.hasText(detail) ? detail.strip() : null;
		return report;
	}

	/** 처리 상태를 바꾼다. 처리 완료·반려면 처리 시각과 관리자를 남기고, 접수로 되돌리면 지운다. */
	public void changeStatus(ReviewReportStatus status, Long adminId, LocalDateTime now) {
		if (this.status == status) {
			return;
		}
		this.status = status;
		if (status == ReviewReportStatus.RECEIVED) {
			this.handledAt = null;
			this.handledBy = null;
		} else {
			this.handledAt = now;
			this.handledBy = adminId;
		}
	}

	/** 빈 문자열이면 메모를 지운다. */
	public void changeAdminMemo(String adminMemo) {
		this.adminMemo = StringUtils.hasText(adminMemo) ? adminMemo.strip() : null;
	}
}
