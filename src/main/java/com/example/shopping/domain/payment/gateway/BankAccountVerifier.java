package com.example.shopping.domain.payment.gateway;

/** 계좌번호와 예금주가 맞는지 확인한다(#241, 토스페이먼츠 계좌인증). */
public interface BankAccountVerifier {

	/** 계좌인증 서비스를 신청해 켜 두었는지 */
	boolean enabled();

	/**
	 * 계좌번호와 예금주가 맞으면 true. 은행 점검 시간이거나 연결할 수 없으면 503(BANK_ACCOUNT_VERIFICATION_UNAVAILABLE),
	 * 은행 코드·계좌번호 형식이 틀렸으면 400(REFUND_ACCOUNT_INVALID)이다.
	 */
	boolean matches(RefundAccount account);
}
