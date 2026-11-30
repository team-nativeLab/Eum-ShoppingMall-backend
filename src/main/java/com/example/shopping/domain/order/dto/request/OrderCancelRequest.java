package com.example.shopping.domain.order.dto.request;

import jakarta.validation.Valid;

/**
 * 고객 주문 취소(#241). 본문은 가상계좌로 입금까지 끝난 주문(주문 상세의 refundAccountRequired가 true)일 때만 보낸다.
 *
 * @param refundAccount 환불받을 계좌. 가상계좌로 입금까지 끝난 주문이면 필수이고, 다른 결제 수단이면 보내지 않는다(보내도 쓰지 않음).
 */
public record OrderCancelRequest(@Valid RefundAccountRequest refundAccount) {
}
