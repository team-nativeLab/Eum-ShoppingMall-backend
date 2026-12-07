package com.example.shopping.domain.product.service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.member.entity.Member;
import com.example.shopping.domain.member.entity.MemberStatus;
import com.example.shopping.domain.member.repository.MemberRepository;
import com.example.shopping.domain.product.dto.request.AdminReviewReportUpdateRequest;
import com.example.shopping.domain.product.dto.request.ReviewReportCreateRequest;
import com.example.shopping.domain.product.dto.response.AdminReviewReportResponse;
import com.example.shopping.domain.product.dto.response.ReviewReportResponse;
import com.example.shopping.domain.product.entity.Product;
import com.example.shopping.domain.product.entity.ProductReview;
import com.example.shopping.domain.product.entity.ProductReviewReport;
import com.example.shopping.domain.product.entity.ProductStatus;
import com.example.shopping.domain.product.entity.ReviewReportStatus;
import com.example.shopping.domain.product.repository.ProductRepository;
import com.example.shopping.domain.product.repository.ProductReviewReportRepository;
import com.example.shopping.domain.product.repository.ProductReviewRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.PageResponse;

import lombok.RequiredArgsConstructor;

/**
 * 리뷰 신고(1-2). 회원은 남의 리뷰를 한 번씩 신고하고, 관리자는 신고를 보고 처리 상태와 메모를 남긴다.
 * 신고는 리뷰를 숨기지 않는다. 숨기기는 관리자 리뷰 관리(PATCH /api/v1/admin/reviews/{reviewId})가 한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReviewReportService {

	static final int MAX_PAGE_SIZE = 100;

	private final ProductReviewReportRepository reportRepository;
	private final ProductReviewRepository reviewRepository;
	private final ProductRepository productRepository;
	private final MemberRepository memberRepository;

	/**
	 * 고객에게 보이는 리뷰만 신고한다(다른 상품의 리뷰·숨긴 리뷰·없는 리뷰는 404). 내 리뷰는 400, 이미 신고했으면 409다.
	 */
	@Transactional
	public ReviewReportResponse report(Long productId, Long reviewId, Long memberId,
			ReviewReportCreateRequest request) {
		memberRepository.findById(memberId)
				.filter(member -> member.getStatus() == MemberStatus.ACTIVE)
				.orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
		ProductReview review = reviewRepository.findById(reviewId)
				.filter(ProductReview::isVisible)
				.filter(r -> r.getProduct().getId().equals(productId))
				.filter(r -> ProductStatus.CUSTOMER_VISIBLE.contains(r.getProduct().getStatus()))
				.orElseThrow(() -> new BusinessException(ErrorCode.REVIEW_NOT_FOUND));
		if (review.getMemberId().equals(memberId)) {
			throw new BusinessException(ErrorCode.REVIEW_REPORT_OWN_REVIEW);
		}
		if (reportRepository.existsByReviewIdAndReporterId(reviewId, memberId)) {
			throw new BusinessException(ErrorCode.REVIEW_REPORT_DUPLICATED);
		}
		try {
			return ReviewReportResponse.from(reportRepository.saveAndFlush(
					ProductReviewReport.create(review, memberId, request.reason(), request.detail())));
		} catch (DataIntegrityViolationException e) {
			// 같은 회원이 같은 리뷰를 동시에 신고하면 유니크 제약이 막는다.
			throw new BusinessException(ErrorCode.REVIEW_REPORT_DUPLICATED);
		}
	}

	/** 관리자 신고 목록. 최근 신고 순 */
	public PageResponse<AdminReviewReportResponse> search(ReviewReportStatus status, Pageable pageable) {
		Pageable page = PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
				Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
		Page<ProductReviewReport> reports = reportRepository.search(status, page);
		Set<Long> reviewIds = reports.map(ProductReviewReport::getReviewId).toSet();
		Set<Long> productIds = reports.map(ProductReviewReport::getProductId).toSet();
		Set<Long> reporterIds = reports.map(ProductReviewReport::getReporterId).toSet();
		Map<Long, ProductReview> reviews = reviewRepository.findAllById(reviewIds).stream()
				.collect(Collectors.toMap(ProductReview::getId, Function.identity()));
		Map<Long, Product> products = productRepository.findAllById(productIds).stream()
				.collect(Collectors.toMap(Product::getId, Function.identity()));
		Map<Long, Member> reporters = memberRepository.findAllById(reporterIds).stream()
				.collect(Collectors.toMap(Member::getId, Function.identity()));
		return PageResponse.from(reports.map(report -> toAdmin(report, reviews.get(report.getReviewId()),
				products.get(report.getProductId()), reporters.get(report.getReporterId()))));
	}

	/** 처리 상태·메모 변경. 없는 신고면 404 */
	@Transactional
	public AdminReviewReportResponse update(Long reportId, Long adminId, AdminReviewReportUpdateRequest request) {
		ProductReviewReport report = reportRepository.findById(reportId)
				.orElseThrow(() -> new BusinessException(ErrorCode.REVIEW_REPORT_NOT_FOUND));
		if (request.status() != null) {
			report.changeStatus(request.status(), adminId, LocalDateTime.now());
		}
		if (request.adminMemo() != null) {
			report.changeAdminMemo(request.adminMemo());
		}
		reportRepository.saveAndFlush(report);
		return toAdmin(report, reviewRepository.findById(report.getReviewId()).orElse(null),
				productRepository.findById(report.getProductId()).orElse(null),
				memberRepository.findById(report.getReporterId()).orElse(null));
	}

	private static AdminReviewReportResponse toAdmin(ProductReviewReport report, ProductReview review,
			Product product, Member reporter) {
		return AdminReviewReportResponse.of(report, review, product == null ? null : product.getName(),
				reporter == null ? null : reporter.getName());
	}
}
