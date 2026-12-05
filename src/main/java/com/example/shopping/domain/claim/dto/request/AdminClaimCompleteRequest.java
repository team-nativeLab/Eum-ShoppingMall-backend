package com.example.shopping.domain.claim.dto.request;

import com.example.shopping.domain.order.dto.request.RefundAccountRequest;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

/**
 * 신청 완료 처리(#258). 본문 없이 보내면 모두 기본값이다.
 *
 * @param reason            취소 사유(200자 이하, 취소 신청만). 주문 상세의 cancelReason으로 보인다. 없으면 "고객 취소 신청: {신청 사유}"
 * @param buyerPaysShipping 반품·교환 배송비를 고객이 내는지. 단순 변심이면 true, 상품 불량·오배송처럼 판매자 사유면 false. 없으면 true
 * @param restock           돌려받은 상품을 재고로 되돌리는지(반품·교환). 불량이면 false. 없으면 true
 * @param refundAccount     환불받을 계좌. 고객이 신청할 때 보낸 계좌 대신 쓸 때만 보낸다(가상계좌 결제만).
 */
public record AdminClaimCompleteRequest(
		@Size(max = 200, message = "취소 사유는 200자 이하여야 합니다.")
		String reason,

		Boolean buyerPaysShipping,

		Boolean restock,

		@Valid
		RefundAccountRequest refundAccount) {

	public static final AdminClaimCompleteRequest DEFAULTS = new AdminClaimCompleteRequest(null, null, null, null);

	public boolean buyerPays() {
		return buyerPaysShipping == null || buyerPaysShipping;
	}

	public boolean restockReturned() {
		return restock == null || restock;
	}
}
