package com.example.shopping.domain.product.dto.request;

import java.util.List;

import com.example.shopping.domain.product.entity.ProductReview;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 리뷰 작성
 *
 * @param orderItemId 리뷰를 쓸 주문 품목. GET /api/v1/me/reviewable-items에서 고른다.
 * @param rating      별점 1~5
 * @param content     리뷰 내용(2,000자 이하)
 * @param imageKeys   사진 리뷰의 사진(1-4). 고객 이미지 업로드(POST /api/v1/me/uploads)가 돌려준 fileKey를 보여 줄 순서대로 5개까지.
 *                    내가 올렸고 아직 쓰지 않은 키만 받는다(아니면 400 UPLOAD_FILE_KEY_INVALID). 없으면 사진 없는 리뷰다.
 */
public record ProductReviewCreateRequest(
		@NotNull(message = "리뷰를 쓸 주문 상품을 골라 주세요.")
		Long orderItemId,

		@NotNull(message = "별점을 골라 주세요.")
		@Min(value = 1, message = "별점은 1~5점입니다.")
		@Max(value = 5, message = "별점은 1~5점입니다.")
		Integer rating,

		@NotBlank(message = "리뷰 내용을 입력해 주세요.")
		@Size(max = 2000, message = "리뷰는 2,000자 이하여야 합니다.")
		String content,

		@Size(max = ProductReview.MAX_IMAGES, message = "리뷰 사진은 5장까지 붙일 수 있습니다.")
		List<@NotBlank(message = "사진 키를 확인해 주세요.") @Size(max = 36, message = "사진 키를 확인해 주세요.") String> imageKeys) {
}
