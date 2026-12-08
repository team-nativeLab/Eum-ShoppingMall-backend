package com.example.shopping.domain.cart.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.cart.dto.request.CartItemAddRequest;
import com.example.shopping.domain.cart.dto.request.CartItemUpdateRequest;
import com.example.shopping.domain.cart.dto.response.CartResponse;
import com.example.shopping.domain.cart.service.CartService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 변경 API도 바뀐 장바구니 전체를 돌려주므로 프론트는 합계를 다시 계산하지 않아도 된다. */
@Tag(name = "장바구니")
@RestController
@RequestMapping("/api/v1/cart")
@RequiredArgsConstructor
public class CartController {

	private final CartService cartService;

	/** WEB-012, 013, 014 장바구니 조회 (금액 미표시 혼합·주문 가능 0 판정 포함) */
	@GetMapping
	public ApiResponse<CartResponse> cart(@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(cartService.getCart(CurrentMember.id(jwt)));
	}

	/**
	 * 장바구니에 옵션을 담는다. 이미 담긴 옵션(같은 skuId)이면 새 줄을 만들지 않고 그 줄의 수량을 더한다. 바뀐 장바구니 전체를 돌려준다.
	 * 담을 때는 재고를 차감하거나 확인하지 않고, 주문할 때 확인한다.
	 * <p>
	 * Idempotency-Key 헤더는 선택이다(3-6). 보내면 같은 회원이 같은 키·같은 본문을 24시간 안에 다시 보냈을 때 수량을 다시 더하지 않고 지금
	 * 장바구니를 돌려주며 Idempotency-Replayed: true를 붙인다(처음이면 false). 보내지 않으면 보낼 때마다 수량을 더한다.
	 * <p>
	 * 실패 응답의 code
	 * <ul>
	 * <li>400 INVALID_INPUT: skuId·quantity가 없거나 quantity가 1보다 작다, JSON 형식이 틀렸다</li>
	 * <li>400 CART_LIMIT_EXCEEDED: 장바구니에 50종이 이미 있는데 새 옵션을 담았다(이미 담긴 옵션의 수량 추가는 된다)</li>
	 * <li>400 IDEMPOTENCY_KEY_INVALID: Idempotency-Key가 영문·숫자·._:-로 된 1~128자가 아니다</li>
	 * <li>401 UNAUTHORIZED·TOKEN_EXPIRED: 로그인이 없거나 Access 토큰이 만료됐다</li>
	 * <li>404 PRODUCT_NOT_FOUND: 옵션이 없거나 판매 중지됐다, 상품이 숨김·삭제 상태다</li>
	 * <li>409 OUT_OF_STOCK: 담긴 수량과 더한 수량이 옵션 하나가 가질 수 있는 재고 상한(10억 개)을 넘는다</li>
	 * <li>409 IDEMPOTENCY_KEY_CONFLICT: 같은 Idempotency-Key를 다른 본문(옵션·수량)으로 보냈다</li>
	 * </ul>
	 */
	@PostMapping("/items")
	@ApiErrorCodes({ ErrorCode.INVALID_INPUT, ErrorCode.CART_LIMIT_EXCEEDED, ErrorCode.IDEMPOTENCY_KEY_INVALID,
			ErrorCode.UNAUTHORIZED, ErrorCode.TOKEN_EXPIRED, ErrorCode.PRODUCT_NOT_FOUND, ErrorCode.OUT_OF_STOCK,
			ErrorCode.IDEMPOTENCY_KEY_CONFLICT })
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", useReturnTypeSchema = true,
			description = "바뀐 장바구니 전체. Idempotency-Key를 보냈으면 Idempotency-Replayed 헤더로 재전송 여부를 알려 준다.",
			headers = @io.swagger.v3.oas.annotations.headers.Header(name = "Idempotency-Replayed",
					description = "Idempotency-Key를 보냈을 때만 붙는다. 처음이면 false, 같은 키의 재전송이라 수량을 더하지 않았으면 true",
					schema = @Schema(type = "string", allowableValues = { "true", "false" })))
	public ResponseEntity<ApiResponse<CartResponse>> addItem(@AuthenticationPrincipal Jwt jwt,
			@Parameter(description = "선택. 재시도해도 한 번만 담기는 키. 1~128자 ASCII 영문·숫자·._:-")
			@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
			@Valid @RequestBody CartItemAddRequest request) {
		CartService.AddResult result = cartService.addItem(CurrentMember.id(jwt), request, idempotencyKey);
		ResponseEntity.BodyBuilder response = ResponseEntity.ok();
		if (idempotencyKey != null) {
			response.header("Idempotency-Replayed", Boolean.toString(result.replayed()));
		}
		return response.body(ApiResponse.ok(result.cart()));
	}

	/**
	 * WEB-012 수량·선택 여부 변경
	 *
	 * @param skuId 장바구니에 담은 옵션(SKU) ID
	 */
	@PatchMapping("/items/{skuId}")
	@ApiErrorCodes({ ErrorCode.CART_ITEM_NOT_FOUND, ErrorCode.OUT_OF_STOCK })
	public ApiResponse<CartResponse> updateItem(@AuthenticationPrincipal Jwt jwt, @PathVariable Long skuId,
			@Valid @RequestBody CartItemUpdateRequest request) {
		return ApiResponse.ok(cartService.updateItem(CurrentMember.id(jwt), skuId, request));
	}

	/**
	 * 장바구니에서 옵션을 뺀다. 바뀐 장바구니 전체를 돌려준다.
	 *
	 * @param skuId 장바구니에 담은 옵션(SKU) ID
	 */
	@DeleteMapping("/items/{skuId}")
	@ApiErrorCodes(ErrorCode.CART_ITEM_NOT_FOUND)
	public ApiResponse<CartResponse> removeItem(@AuthenticationPrincipal Jwt jwt, @PathVariable Long skuId) {
		return ApiResponse.ok(cartService.removeItem(CurrentMember.id(jwt), skuId));
	}
}
