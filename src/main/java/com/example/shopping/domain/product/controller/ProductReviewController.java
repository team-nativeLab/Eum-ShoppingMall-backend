package com.example.shopping.domain.product.controller;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.product.dto.request.ProductReviewCreateRequest;
import com.example.shopping.domain.product.dto.request.ProductReviewUpdateRequest;
import com.example.shopping.domain.product.dto.response.ProductReviewResponse;
import com.example.shopping.domain.product.dto.response.ProductReviewSummaryResponse;
import com.example.shopping.domain.product.dto.response.ReviewableItemResponse;
import com.example.shopping.domain.product.service.ProductReviewService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 상품 리뷰. 목록·요약은 누구나, 작성은 배송이 끝난 주문의 상품을 산 회원만 */
@Tag(name = "상품 리뷰")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ProductReviewController {

	private final ProductReviewService productReviewService;

	/**
	 * 리뷰 목록. sort = latest(기본) | rating_high | rating_low, size는 50까지. 리뷰마다 사진(images[])을 함께 준다.
	 *
	 * @param productId 상품 ID
	 * @param sort      latest(기본) | rating_high | rating_low
	 * @param photoOnly true면 사진이 한 장 이상 있는 리뷰(사진 리뷰)만. 기본 false
	 */
	@GetMapping("/products/{productId}/reviews")
	public ApiResponse<PageResponse<ProductReviewResponse>> reviews(@PathVariable Long productId,
			@RequestParam(required = false) String sort,
			@RequestParam(defaultValue = "false") boolean photoOnly, @AuthenticationPrincipal Jwt jwt,
			@PageableDefault(size = 10) Pageable pageable) {
		return ApiResponse.ok(productReviewService.list(productId, sort, photoOnly, CurrentMember.idOrNull(jwt),
				pageable));
	}

	/**
	 * 평균 별점과 별점별 리뷰 수
	 *
	 * @param productId 상품 ID
	 */
	@GetMapping("/products/{productId}/reviews/summary")
	public ApiResponse<ProductReviewSummaryResponse> summary(@PathVariable Long productId) {
		return ApiResponse.ok(productReviewService.summary(productId));
	}

	/**
	 * 리뷰 작성. 주문 품목(orderItemId)마다 하나. 사진은 고객 이미지 업로드(POST /api/v1/me/uploads)로 먼저 올리고 받은 fileKey를
	 * imageKeys로 5개까지 보낸다. 남이 올렸거나 이미 쓴 키, 오래된 키, 같은 키를 두 번 보내면 400(UPLOAD_FILE_KEY_INVALID)이다.
	 * 사진은 쓸 때 정하고, 리뷰 수정(PATCH)으로는 바꾸지 않는다.
	 *
	 * @param productId 상품 ID
	 */
	@PostMapping("/products/{productId}/reviews")
	@ResponseStatus(HttpStatus.CREATED)
	@ApiErrorCodes({ ErrorCode.REVIEW_NOT_ALLOWED, ErrorCode.REVIEW_ALREADY_WRITTEN, ErrorCode.UPLOAD_FILE_KEY_INVALID,
			ErrorCode.PRODUCT_NOT_FOUND })
	public ApiResponse<ProductReviewResponse> create(@PathVariable Long productId, @AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody ProductReviewCreateRequest request) {
		return ApiResponse.ok(productReviewService.create(productId, CurrentMember.id(jwt), request));
	}

	/**
	 * 내 리뷰 수정(#234). 보낸 항목(별점, 내용)만 바꾸고 관리자 답글은 그대로 둔다. 남의 리뷰면 404(REVIEW_NOT_FOUND)
	 *
	 * @param productId 상품 ID
	 * @param reviewId  리뷰 ID
	 */
	@PatchMapping("/products/{productId}/reviews/{reviewId}")
	public ApiResponse<ProductReviewResponse> update(@PathVariable Long productId, @PathVariable Long reviewId,
			@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ProductReviewUpdateRequest request) {
		return ApiResponse.ok(productReviewService.update(productId, reviewId, CurrentMember.id(jwt), request));
	}

	/**
	 * 내 리뷰 삭제(#234). 지우면 그 주문 상품의 리뷰를 다시 쓸 수 있다. 남의 리뷰면 404(REVIEW_NOT_FOUND)
	 *
	 * @param productId 상품 ID
	 * @param reviewId  리뷰 ID
	 */
	@DeleteMapping("/products/{productId}/reviews/{reviewId}")
	public ApiResponse<Void> delete(@PathVariable Long productId, @PathVariable Long reviewId,
			@AuthenticationPrincipal Jwt jwt) {
		productReviewService.delete(productId, reviewId, CurrentMember.id(jwt));
		return ApiResponse.ok(null);
	}

	/** 리뷰를 쓸 수 있는 내 주문 상품(배송 완료, 아직 리뷰 없음) */
	@GetMapping("/me/reviewable-items")
	public ApiResponse<List<ReviewableItemResponse>> reviewableItems(@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(productReviewService.reviewableItems(CurrentMember.id(jwt)));
	}
}
