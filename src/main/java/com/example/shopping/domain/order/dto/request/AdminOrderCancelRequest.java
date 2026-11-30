package com.example.shopping.domain.order.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 관리자 주문 취소
 *
 * @param reason        취소 사유(200자 이하). 주문 상세의 cancelReason으로 보인다.
 * @param refundAccount 환불받을 계좌(#241). 가상계좌로 입금까지 끝난 주문(주문 상세의 refundAccountRequired가 true)이면 필수다.
 *                      고객에게 받은 계좌를 넣는다. 다른 결제 수단이면 보내지 않는다.
 */
public record AdminOrderCancelRequest(
		@NotBlank @Size(max = 200) String reason,

		@Valid RefundAccountRequest refundAccount) {
}
