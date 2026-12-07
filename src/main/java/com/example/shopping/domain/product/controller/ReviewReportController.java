package com.example.shopping.domain.product.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.product.dto.request.ReviewReportCreateRequest;
import com.example.shopping.domain.product.dto.response.ReviewReportResponse;
import com.example.shopping.domain.product.service.ReviewReportService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 리뷰 신고(1-2). 로그인한 회원이 남의 리뷰를 신고한다. */
@Tag(name = "상품 리뷰")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ReviewReportController {

	private final ReviewReportService reviewReportService;

	/**
	 * 리뷰 신고. 로그인이 필요하다(없으면 401). 같은 리뷰는 회원마다 한 번만 신고할 수 있어 다시 신고하면 409(REVIEW_REPORT_DUPLICATED),
	 * 내가 쓴 리뷰를 신고하면 400(REVIEW_REPORT_OWN_REVIEW)이다. 고객에게 보이지 않거나 이 상품의 리뷰가 아니면 404(REVIEW_NOT_FOUND).
	 * 신고는 처리 상태 RECEIVED(접수)로 들어가 관리자 신고 목록에 보이고, 리뷰를 바로 숨기지는 않는다. IP당 분당 요청 수를 제한한다(429).
	 *
	 * @param productId 상품 ID
	 * @param reviewId  리뷰 ID
	 */
	@PostMapping("/products/{productId}/reviews/{reviewId}/reports")
	@ResponseStatus(HttpStatus.CREATED)
	@ApiErrorCodes({ ErrorCode.REVIEW_NOT_FOUND, ErrorCode.REVIEW_REPORT_OWN_REVIEW, ErrorCode.REVIEW_REPORT_DUPLICATED })
	public ApiResponse<ReviewReportResponse> report(@PathVariable Long productId, @PathVariable Long reviewId,
			@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ReviewReportCreateRequest request) {
		return ApiResponse.ok(reviewReportService.report(productId, reviewId, CurrentMember.id(jwt), request));
	}
}
