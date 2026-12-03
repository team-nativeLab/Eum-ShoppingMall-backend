package com.example.shopping.domain.product.dto.request;

import com.example.shopping.global.validation.ValidationPatterns;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 내 리뷰 수정(#234). 보낸 항목만 바꾼다.
 *
 * @param rating  별점 1~5. 생략하면 그대로
 * @param content 리뷰 내용(2,000자 이하). 생략하면 그대로
 */
public record ProductReviewUpdateRequest(
		@Min(value = 1, message = "별점은 1~5점입니다.")
		@Max(value = 5, message = "별점은 1~5점입니다.")
		Integer rating,

		@Pattern(regexp = ValidationPatterns.HAS_TEXT, message = "리뷰 내용을 입력해 주세요.")
		@Size(max = 2000, message = "리뷰는 2,000자 이하여야 합니다.")
		String content) {
}
