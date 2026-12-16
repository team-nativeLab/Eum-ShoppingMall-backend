package com.example.shopping.domain.wishlist.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.product.dto.response.ProductSummaryResponse;

/**
 * 찜 목록의 한 줄.
 *
 * @param product  상품 목록과 같은 상품 요약. 품절이면 soldOut이 true다.
 * @param wishedAt 찜한 시각
 */
public record WishlistItemResponse(ProductSummaryResponse product, LocalDateTime wishedAt) {
}
