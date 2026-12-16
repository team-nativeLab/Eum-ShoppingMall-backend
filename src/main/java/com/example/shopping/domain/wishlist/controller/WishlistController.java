package com.example.shopping.domain.wishlist.controller;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.wishlist.dto.response.WishlistItemResponse;
import com.example.shopping.domain.wishlist.service.WishlistService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 찜(관심 상품). 로그인한 회원 본인의 찜만 다룬다. */
@Tag(name = "찜")
@RestController
@RequestMapping("/api/v1/me/wishlist")
@RequiredArgsConstructor
public class WishlistController {

	private final WishlistService wishlistService;

	/**
	 * 내 찜 목록. 최근에 찜한 상품부터. 품절 상품은 남기고(soldOut), 숨김·삭제된 상품은 빠진다.
	 * page(0부터)·size(기본 20)로 나눈다.
	 */
	@GetMapping
	public ApiResponse<PageResponse<WishlistItemResponse>> list(@AuthenticationPrincipal Jwt jwt,
			@PageableDefault(size = 20) Pageable pageable) {
		return ApiResponse.ok(wishlistService.list(CurrentMember.id(jwt), pageable));
	}

	/** 찜한 상품 ID 전체(최근에 찜한 상품부터). 상품 목록·상세에서 하트를 칠할 때 쓴다. */
	@GetMapping("/product-ids")
	public ApiResponse<List<Long>> productIds(@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(wishlistService.productIds(CurrentMember.id(jwt)));
	}

	/**
	 * 찜 등록. 이미 찜한 상품이어도 200이다. 1,000개까지 찜할 수 있다.
	 *
	 * @param productId 상품 ID
	 */
	@PutMapping("/{productId}")
	@ApiErrorCodes({ ErrorCode.PRODUCT_NOT_FOUND, ErrorCode.WISHLIST_LIMIT_EXCEEDED })
	public ApiResponse<Void> add(@AuthenticationPrincipal Jwt jwt, @PathVariable Long productId) {
		wishlistService.add(CurrentMember.id(jwt), productId);
		return ApiResponse.ok(null);
	}

	/**
	 * 찜 해제. 찜하지 않은 상품이어도 200이다.
	 *
	 * @param productId 상품 ID
	 */
	@DeleteMapping("/{productId}")
	public ApiResponse<Void> remove(@AuthenticationPrincipal Jwt jwt, @PathVariable Long productId) {
		wishlistService.remove(CurrentMember.id(jwt), productId);
		return ApiResponse.ok(null);
	}
}
