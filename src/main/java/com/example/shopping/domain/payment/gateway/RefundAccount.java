package com.example.shopping.domain.payment.gateway;

/**
 * 가상계좌 결제를 환불받을 계좌(#241). 토스페이먼츠 결제 취소의 refundReceiveAccount에 그대로 보낸다.
 *
 * @param bankCode      은행 코드(RefundBank의 토스페이먼츠 두 자리 코드, 예: 우리은행 20)
 * @param accountNumber 계좌번호(숫자만)
 * @param holderName    예금주
 */
public record RefundAccount(String bankCode, String accountNumber, String holderName) {

	/** 계좌번호·예금주는 로그에 남기지 않는다. */
	@Override
	public String toString() {
		return "RefundAccount[bankCode=" + bankCode + ", accountNumber=****, holderName=****]";
	}
}
