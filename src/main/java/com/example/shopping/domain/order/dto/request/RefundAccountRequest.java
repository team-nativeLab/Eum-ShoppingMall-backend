package com.example.shopping.domain.order.dto.request;

import com.example.shopping.domain.payment.gateway.RefundAccount;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 가상계좌 결제를 환불받을 계좌(#241)
 *
 * @param bankCode      은행 코드. 은행 목록(GET /api/v1/refund-banks)의 code(토스페이먼츠 두 자리 코드, 예: 우리은행 20,
 *                      신한은행 88, KB국민은행 06, 카카오뱅크 90). 목록에 없는 코드는 400(INVALID_INPUT)이다.
 * @param accountNumber 계좌번호(숫자 6~20자리). 숫자 사이의 하이픈(-)은 넣어도 되고 빼고 쓴다.
 * @param holderName    예금주(50자 이하). 통장에 적힌 이름과 같아야 환불된다.
 */
public record RefundAccountRequest(
		@NotBlank(message = "환불받을 은행을 골라 주세요.")
		@RefundBankCode
		String bankCode,

		@NotBlank(message = "환불받을 계좌번호를 입력해 주세요.")
		@Pattern(regexp = "^[0-9](-?[0-9]){5,19}$", message = "계좌번호는 숫자 6~20자리로 입력해 주세요.")
		String accountNumber,

		@NotBlank(message = "예금주를 입력해 주세요.")
		@Size(max = 50, message = "예금주는 50자 이하여야 합니다.")
		String holderName) {

	public RefundAccount toRefundAccount() {
		return new RefundAccount(bankCode, accountNumber.replace("-", ""), holderName.trim());
	}

	@Override
	public String toString() {
		return "RefundAccountRequest[bankCode=" + bankCode + ", accountNumber=****, holderName=****]";
	}
}
