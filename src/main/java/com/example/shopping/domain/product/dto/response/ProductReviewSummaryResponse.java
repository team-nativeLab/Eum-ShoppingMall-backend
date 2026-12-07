package com.example.shopping.domain.product.dto.response;

import java.util.Map;

/**
 * 상품 리뷰 요약
 *
 * @param productId        상품 ID
 * @param averageRating    보이는 리뷰의 평균 별점(소수 첫째 자리). 리뷰가 없으면 null
 * @param totalCount       보이는 리뷰 수
 * @param ratingCounts     별점(1~5)별 리뷰 수. 리뷰가 없는 별점도 0으로 넣는다.
 * @param photoReviewCount 보이는 리뷰 중 사진이 한 장 이상 있는 리뷰 수(1-4). 목록의 photoOnly=true 결과 수와 같다.
 */
public record ProductReviewSummaryResponse(
		Long productId,
		Double averageRating,
		long totalCount,
		Map<Integer, Long> ratingCounts,
		long photoReviewCount) {
}
