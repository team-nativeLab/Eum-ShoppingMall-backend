package com.example.shopping.domain.claim.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.claim.dto.request.ClaimCreateRequest;
import com.example.shopping.domain.claim.dto.request.ClaimReturnInvoiceRequest;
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
	 * 취소 품목이 주문 전체가 아니면 400(CLAIM_PARTIAL_CANCEL_NOT_SUPPORTED), 교환 옵션(exchangeSkuId)이 맞지 않으면
	 * 400(CLAIM_EXCHANGE_OPTION_INVALID), 그 옵션의 재고가 모자라면 409(CLAIM_EXCHANGE_OUT_OF_STOCK)이다.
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
	 * 접수(REQUESTED) 상태의 내 신청을 철회한다. 철회하면 WITHDRAWN이 되고 같은 주문에 다시 신청할 수 있다.
	 * 처리 중이거나 끝난 신청이면 409(CLAIM_WITHDRAW_NOT_ALLOWED), 다른 회원의 신청이면 404(CLAIM_NOT_FOUND)다.
	 *
	 * @param claimId 신청 ID
	 */
	@PostMapping("/me/claims/{claimId}/withdraw")
	public ApiResponse<ClaimResponse> withdraw(@AuthenticationPrincipal Jwt jwt, @PathVariable Long claimId) {
		return ApiResponse.ok(claimService.withdraw(CurrentMember.id(jwt), claimId));
	}

	/**
	 * 직접 발송(returnMethod DIRECT)한 반품·교환 상품의 택배사·송장번호를 넣는다. 다시 보내면 바꾼다.
	 * 방문 회수(PICKUP)나 취소면 409(CLAIM_INVOICE_NOT_ALLOWED, 방문 회수 송장은 관리자가 넣는다),
	 * 처리가 끝난 신청이면 409(CLAIM_STATUS_CHANGE_NOT_ALLOWED)다.
	 *
	 * @param claimId 신청 ID
	 */
	@PutMapping("/me/claims/{claimId}/return-invoice")
	public ApiResponse<ClaimResponse> registerReturnInvoice(@AuthenticationPrincipal Jwt jwt,
			@PathVariable Long claimId, @Valid @RequestBody ClaimReturnInvoiceRequest request) {
		return ApiResponse.ok(claimService.registerReturnInvoice(CurrentMember.id(jwt), claimId, request));
	}

	/**
	 * 내 취소·반품·교환 신청 목록. 최근 신청부터이며 정렬(sort)은 받지 않는다(보내도 무시한다)
	 *
	 * @param orderNo 이 주문번호의 신청만. 없으면 모두
	 */
	@GetMapping("/me/claims")
	public ApiResponse<PageResponse<ClaimResponse>> myClaims(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(required = false) String orderNo, @PageableDefault(size = 20) Pageable pageable) {
		return ApiResponse.ok(claimService.myClaims(CurrentMember.id(jwt), orderNo, pageable));
	}
}
