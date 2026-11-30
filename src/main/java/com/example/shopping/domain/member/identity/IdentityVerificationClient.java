package com.example.shopping.domain.member.identity;

/** 휴대폰 본인인증 결과를 본인인증 대행사에서 확인한다(#239). */
public interface IdentityVerificationClient {

	/** 키가 설정되어 본인인증을 쓸 수 있는지 */
	boolean configured();

	/**
	 * 본인인증 결과를 조회한다. 인증을 마치지 않았거나 없거나 오래된 인증이면 400(IDENTITY_VERIFICATION_FAILED),
	 * 대행사에 연결할 수 없으면 503(IDENTITY_PROVIDER_UNAVAILABLE)이다.
	 */
	VerifiedIdentity fetch(String identityVerificationId);
}
