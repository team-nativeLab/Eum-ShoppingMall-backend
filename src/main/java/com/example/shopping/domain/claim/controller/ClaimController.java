package com.example.shopping.domain.claim.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.claim.dto.request.ClaimCreateRequest;
import com.example.shopping.domain.claim.dto.response.ClaimResponse;
import com.example.shopping.domain.claim.service.ClaimService;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 고객 취소·반품·교환 신청(#258). 신청은 관리자가 확인해 완료하거나 거절한다.
 * 배송 전 주문은 신청 없이 바로 취소(POST /api/v1/orders/{orderNo}/cancel)할 수도 있다.
 */
@Tag(name = "취소·반품·교환")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ClaimController {

	private final ClaimService claimService;

	/**
	 * 취소·반품·교환 신청. 취소는 배송 전 주문 전체, 반품·교환은 배송중·배송완료 주문의 품목을 신청한다(요청 본문 설명 참고).
	 * 주문 상태가 맞지 않으면 409(CLAIM_NOT_ALLOWED), 처리 중인 신청이 있으면 409(CLAIM_IN_PROGRESS),
	 * 반품·교환에 회수 정보가 없으면 400(CLAIM_RETURN_INFO_REQUIRED), 품목이 없으면 400(CLAIM_ITEMS_REQUIRED),
	 * 이 주문의 품목이 아니면 400(CLAIM_ITEM_INVALID), 수량이 남은 수량보다 많으면 400(CLAIM_QUANTITY_EXCEEDED),
	 * 취소 품목이 주문 전체가 아니면 400(CLAIM_PARTIAL_CANCEL_NOT_SUPPORTED)이다.
	 * 가상계좌로 입금까지 끝난 주문의 반품·결제 뒤 취소는 환불 계좌가 없으면 400(REFUND_ACCOUNT_REQUIRED),
	 * 예금주가 다르면 400(REFUND_ACCOUNT_HOLDER_MISMATCH)이다.
	 *
	 * @param orderNo 주문번호
	 */
	@PostMapping("/orders/{orderNo}/claims")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<ClaimResponse> submit(@AuthenticationPrincipal Jwt jwt, @PathVariable String orderNo,
			@Valid @RequestBody ClaimCreateRequest request) {
		return ApiResponse.ok(claimService.submit(CurrentMember.id(jwt), orderNo, request));
	}

	/**
	 * 내 취소·반품·교환 신청 목록. 최근 신청부터
	 *
	 * @param orderNo 이 주문번호의 신청만. 없으면 모두
	 */
	@GetMapping("/me/claims")
	public ApiResponse<PageResponse<ClaimResponse>> myClaims(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(required = false) String orderNo, @PageableDefault(size = 20) Pageable pageable) {
		return ApiResponse.ok(claimService.myClaims(CurrentMember.id(jwt), orderNo, pageable));
	}
}
