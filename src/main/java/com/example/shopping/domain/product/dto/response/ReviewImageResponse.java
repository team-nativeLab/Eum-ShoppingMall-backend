package com.example.shopping.domain.product.dto.response;

import java.util.List;

import com.example.shopping.domain.product.entity.ProductReview;

/**
 * 사진 리뷰의 사진 한 장(1-4)
 *
 * @param url 사진의 공개 주소(S3면 https://…, 로컬 저장이면 /files/…)
 */
public record ReviewImageResponse(String url) {

	/** 리뷰의 사진. 사진이 없으면 빈 목록 */
	public static List<ReviewImageResponse> of(ProductReview review) {
		return review.getImages().stream().map(image -> new ReviewImageResponse(image.getUrl())).toList();
	}
}
