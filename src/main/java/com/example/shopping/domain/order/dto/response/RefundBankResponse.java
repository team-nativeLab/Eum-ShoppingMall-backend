package com.example.shopping.domain.order.dto.response;

import com.example.shopping.domain.payment.gateway.RefundBank;

/**
 * 환불 계좌 은행(#241)
 *
 * @param code 은행 코드(토스페이먼츠 두 자리 코드, 예: 88). 환불 계좌의 bankCode로 보낸다.
 * @param name 화면에 보여 줄 은행 이름(예: 신한은행)
 */
public record RefundBankResponse(String code, String name) {

	public static RefundBankResponse from(RefundBank bank) {
		return new RefundBankResponse(bank.code(), bank.displayName());
	}
}
