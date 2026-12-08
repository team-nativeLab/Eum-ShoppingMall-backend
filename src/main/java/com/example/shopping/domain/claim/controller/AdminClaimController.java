package com.example.shopping.domain.claim.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.claim.dto.request.AdminClaimCompleteRequest;
import com.example.shopping.domain.claim.dto.request.AdminClaimUpdateRequest;
import com.example.shopping.domain.claim.dto.response.AdminClaimResponse;
import com.example.shopping.domain.claim.dto.response.ClaimRefundPreviewResponse;
import com.example.shopping.domain.claim.entity.ClaimStatus;
import com.example.shopping.domain.claim.entity.ClaimType;
import com.example.shopping.domain.claim.service.AdminClaimService;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 관리자 취소·반품·교환 신청 처리(#258). 회수지 등 개인정보가 보이는 조회는 감사 로그에 남는다.
 * 접수(REQUESTED) → 처리 중(PROCESSING, 선택) → 완료(COMPLETED, POST .../complete) 또는 거절(REJECTED, PATCH).
 * 고객은 접수 상태에서 철회(WITHDRAWN)할 수 있다.
 */
@Tag(name = "취소·반품·교환 관리")
@RestController
@RequestMapping("/api/v1/admin/claims")
@RequiredArgsConstructor
public class AdminClaimController {

	private final AdminClaimService adminClaimService;

	/**
	 * 신청 목록·검색. 최근 신청부터. 상태 이력(statusHistory)은 상세에서만 준다.
	 *
	 * @param type     이 유형의 신청만. CANCEL(취소), RETURN(반품), EXCHANGE(교환). 없으면 모두
	 * @param status   이 상태의 신청만. REQUESTED(접수), PROCESSING(처리 중), COMPLETED(완료), REJECTED(거절), WITHDRAWN(철회).
	 *                 없으면 모두
	 * @param orderNo  이 주문번호(전체)의 신청만
	 * @param memberId 이 회원(회원 ID)의 신청만
	 */
	@GetMapping
	public ApiResponse<PageResponse<AdminClaimResponse>> claims(@RequestParam(required = false) ClaimType type,
			@RequestParam(required = false) ClaimStatus status, @RequestParam(required = false) String orderNo,
			@RequestParam(required = false) Long memberId, @PageableDefault(size = 20) Pageable pageable) {
		return ApiResponse.ok(adminClaimService.search(type, status, orderNo, memberId, pageable));
	}

	/**
	 * 신청 상세(상태 이력 포함)
	 *
	 * @param claimId 신청 ID
	 */
	@GetMapping("/{claimId}")
	public ApiResponse<AdminClaimResponse> claim(@PathVariable Long claimId) {
		return ApiResponse.ok(adminClaimService.detail(claimId));
	}

	/**
	 * 반품 환불 예정 금액. 완료할 때와 같은 계산이고 아무것도 바꾸지 않는다. 완료 버튼 전에 금액을 보여 줄 때 쓴다.
	 * 반품이 아니거나 처리가 끝났으면 409(CLAIM_STATUS_CHANGE_NOT_ALLOWED), 환불을 처리하고 있으면 409(CLAIM_REFUND_IN_PROGRESS)다.
	 *
	 * @param claimId           신청 ID
	 * @param buyerPaysShipping 반품 배송비를 고객이 내는지(완료 요청의 buyerPaysShipping과 같다). 없으면 true
	 */
	@GetMapping("/{claimId}/refund-preview")
	public ApiResponse<ClaimRefundPreviewResponse> refundPreview(@PathVariable Long claimId,
			@RequestParam(defaultValue = "true") boolean buyerPaysShipping) {
		return ApiResponse.ok(adminClaimService.refundPreview(claimId, buyerPaysShipping));
	}

	/**
	 * 상태(처리 중·거절), 내부 메모, 송장(회수·교환 발송)을 바꾼다. 보낸 항목만 바꾼다(요청 본문 설명 참고).
	 * 바꿀 수 없는 상태면 409(CLAIM_STATUS_CHANGE_NOT_ALLOWED), 환불을 처리하고 있는 반품이면 409(CLAIM_REFUND_IN_PROGRESS),
	 * status가 COMPLETED면 400(CLAIM_COMPLETE_SEPARATELY)이다. PG 취소 결과를 확인하고 있는 주문의 취소 신청은 거절할 수 없다.
	 *
	 * @param claimId 신청 ID
	 */
	@PatchMapping("/{claimId}")
	public ApiResponse<AdminClaimResponse> update(@PathVariable Long claimId,
			@Valid @RequestBody AdminClaimUpdateRequest request) {
		return ApiResponse.ok(adminClaimService.update(claimId, request));
	}

	/**
	 * 신청 완료. 본문 없이 보내면 모두 기본값이다(요청 본문 설명 참고).
	 * <ul>
	 * <li>취소: 주문 전체를 취소(환불)한다. 관리자 주문 취소와 같아서 PG 결과를 모르면 202(CANCEL_PENDING_CONFIRMATION)이고
	 * 신청은 처리 중으로 남았다가 취소가 끝나면 완료된다. 배송이 시작된 주문이면 409(CANCEL_NOT_ALLOWED_AFTER_SHIPPING)이니 거절하고
	 * 반품·교환으로 안내한다.</li>
	 * <li>반품: 반품 상품 금액에서 쿠폰 할인·적립금 몫을 뺀 금액을 결제 수단으로, 적립금 몫을 적립금으로 돌려준다. 고객 사유면 반품 배송비를
	 * 빼고, 판매자 사유로 남은 상품을 모두 반품하면 처음 배송비도 돌려준다. PG 결과를 모르면 202(CLAIM_REFUND_PENDING_CONFIRMATION)이고
	 * 보정 작업이 마무리한다. PG가 거절하면 502(CLAIM_REFUND_FAILED)이고 다시 완료할 수 있다.</li>
	 * <li>교환: 교환으로 보낼 옵션(고른 옵션, 없으면 같은 옵션)의 재고를 빼고 restock이면 돌려받은 상품을 재고로 되돌린다.
	 * 보낼 재고가 모자라면 409(CLAIM_EXCHANGE_OUT_OF_STOCK). 결제는 바꾸지 않고 고객 사유면 교환 배송비를 shippingFee에 남긴다.
	 * 발송 송장은 PATCH로 넣는다.</li>
	 * </ul>
	 * 완료·거절된 신청이면 409(CLAIM_STATUS_CHANGE_NOT_ALLOWED), 환불을 처리하고 있으면 409(CLAIM_REFUND_IN_PROGRESS)이다.
	 *
	 * @param claimId 신청 ID
	 */
	@PostMapping("/{claimId}/complete")
	public ApiResponse<AdminClaimResponse> complete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long claimId,
			@Valid @RequestBody(required = false) AdminClaimCompleteRequest request) {
		return ApiResponse.ok(adminClaimService.complete(claimId, CurrentMember.id(jwt),
				request == null ? AdminClaimCompleteRequest.DEFAULTS : request));
	}
}
