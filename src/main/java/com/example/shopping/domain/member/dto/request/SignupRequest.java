package com.example.shopping.domain.member.dto.request;

import com.example.shopping.global.validation.ValidationPatterns;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 이메일 회원가입
 *
 * @param email                  로그인에 쓸 이메일
 * @param password               비밀번호. 공백 없이 영문·숫자·특수문자 8~64자
 * @param name                   이름(50자 이하)
 * @param phone                  연락처(예: 010-1234-5678, 하이픈은 생략 가능)(선택)
 * @param emailVerificationToken 이메일 인증번호 확인(POST /api/v1/auth/email-verifications/confirm)이 준 토큰. 이메일 인증을 요구하는
 *                               설정(SIGNUP_EMAIL_VERIFICATION_REQUIRED=true)이면 필수
 * @param termsAgreed            이용약관 동의. 필수라 true만 받는다.
 * @param privacyAgreed          개인정보 수집·이용 동의. 필수라 true만 받는다.
 * @param marketingAgreed        마케팅 수신 동의(선택)
 * @param identityVerificationId 휴대폰 본인인증 ID(#239, 선택). 보내면 본인인증한 이름·휴대폰 번호로 가입한다(name·phone 무시).
 *                               본인인증을 필수로 하면(SIGNUP_IDENTITY_VERIFICATION_REQUIRED=true) 꼭 보낸다.
 */
public record SignupRequest(
		@NotBlank(message = "이메일을 입력해 주세요.")
		@Email(message = "이메일 형식이 올바르지 않습니다.")
		@Pattern(regexp = ValidationPatterns.ASCII_EMAIL, message = "이메일은 영문·숫자·기호로만 입력해 주세요.")
		@Size(max = 255, message = "이메일은 255자 이하여야 합니다.")
		String email,

		// BCrypt는 72바이트까지만 처리하므로 1바이트 문자(영문·숫자·특수문자)로 제한한다.
		@NotBlank(message = "비밀번호를 입력해 주세요.")
		@Pattern(regexp = "^[\\x21-\\x7E]{8,64}$", message = "비밀번호는 공백 없이 영문·숫자·특수문자 8~64자여야 합니다.")
		String password,

		@NotBlank(message = "이름을 입력해 주세요.")
		@Size(max = 50, message = "이름은 50자 이하여야 합니다.")
		String name,

		// 선택 입력
		@Pattern(regexp = ValidationPatterns.PHONE, message = "연락처 형식이 올바르지 않습니다.")
		String phone,

		// 이메일 인증(POST /api/v1/auth/email-verifications/confirm)으로 받은 토큰.
		// SIGNUP_EMAIL_VERIFICATION_REQUIRED=true면 필수다.
		@Size(max = 100, message = "이메일 인증 토큰이 올바르지 않습니다.")
		String emailVerificationToken,
		// 이용약관·개인정보 수집·이용 동의는 필수, 마케팅 수신 동의는 선택이다(#21).
		@NotNull(message = "이용약관에 동의해 주세요.")
		@AssertTrue(message = "이용약관에 동의해 주세요.")
		Boolean termsAgreed,
		@NotNull(message = "개인정보 수집·이용에 동의해 주세요.")
		@AssertTrue(message = "개인정보 수집·이용에 동의해 주세요.")
		Boolean privacyAgreed,
		Boolean marketingAgreed,

		@Size(max = 100, message = "본인인증 정보가 올바르지 않습니다.")
		String identityVerificationId) {

	/** 요청 객체가 로그에 찍히더라도 비밀번호는 남지 않게 한다. */
	@Override
	public String toString() {
		return "SignupRequest[email=" + email + ", password=****, name=" + name + ", phone=" + phone
				+ ", emailVerificationToken=" + (emailVerificationToken == null ? null : "****")
				+ ", termsAgreed=" + termsAgreed + ", privacyAgreed=" + privacyAgreed
				+ ", marketingAgreed=" + marketingAgreed + "]";
	}
}
