package com.example.shopping.domain.order.dto.response;

/**
 * 환불 계좌 확인 결과(#241)
 *
 * @param valid 계좌번호와 예금주가 맞는지. false면 예금주나 계좌번호를 다시 입력하게 한다.
 */
public record RefundAccountVerifyResponse(boolean valid) {
}
