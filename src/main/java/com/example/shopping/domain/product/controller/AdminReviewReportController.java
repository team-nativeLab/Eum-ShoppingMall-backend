package com.example.shopping.domain.product.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.product.dto.request.AdminReviewReportUpdateRequest;
import com.example.shopping.domain.product.dto.response.AdminReviewReportResponse;
import com.example.shopping.domain.product.entity.ReviewReportStatus;
import com.example.shopping.domain.product.service.ReviewReportService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 관리자 리뷰 신고 관리(1-2). 신고한 회원 정보가 보여 조회도 감사 로그에 남는다. */
@Tag(name = "리뷰 관리")
@RestController
@RequestMapping("/api/v1/admin/review-reports")
@RequiredArgsConstructor
public class AdminReviewReportController {

	private final ReviewReportService reviewReportService;

	/**
	 * 리뷰 신고 목록. 최근 신고 순이고 size는 100까지다.
	 *
	 * @param status 이 처리 상태의 신고만. RECEIVED(접수), RESOLVED(처리 완료), REJECTED(반려). 없으면 모두
	 */
	@GetMapping
	public ApiResponse<PageResponse<AdminReviewReportResponse>> reports(
			@RequestParam(required = false) ReviewReportStatus status,
			@PageableDefault(size = 20) Pageable pageable) {
		return ApiResponse.ok(reviewReportService.search(status, pageable));
	}

	/**
	 * 신고 처리 상태와 메모 변경. 보낸 항목만 바꾼다. 없는 신고면 404(REVIEW_REPORT_NOT_FOUND)
	 *
	 * @param reportId 신고 ID
	 */
	@PatchMapping("/{reportId}")
	@ApiErrorCodes(ErrorCode.REVIEW_REPORT_NOT_FOUND)
	public ApiResponse<AdminReviewReportResponse> update(@AuthenticationPrincipal Jwt jwt, @PathVariable Long reportId,
			@Valid @RequestBody AdminReviewReportUpdateRequest request) {
		return ApiResponse.ok(reviewReportService.update(reportId, CurrentMember.id(jwt), request));
	}
}
