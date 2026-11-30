package com.example.shopping.domain.member.dto.request;

import com.example.shopping.global.validation.ValidationPatterns;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 휴대폰 본인인증으로 비밀번호 재설정(#239)
 *
 * @param identityVerificationId 포트원 SDK에 넘긴 본인인증 ID. 인증을 마친 뒤 10분 안에 한 번만 쓸 수 있다.
 * @param email                  비밀번호를 바꿀 계정의 이메일. 본인인증한 이름·휴대폰 번호와 가입 정보가 같아야 한다.
 * @param newPassword            새 비밀번호. 공백 없이 영문·숫자·특수문자 8~64자
 */
public record PasswordResetIdentityRequest(
		@NotBlank(message = "휴대폰 본인인증을 해 주세요.")
		@Size(max = 100, message = "본인인증 정보가 올바르지 않습니다.")
		String identityVerificationId,

		@NotBlank(message = "이메일을 입력해 주세요.")
		@Email(message = "이메일 형식이 올바르지 않습니다.")
		@Pattern(regexp = ValidationPatterns.ASCII_EMAIL, message = "이메일은 영문·숫자·기호로만 입력해 주세요.")
		@Size(max = 255, message = "이메일은 255자 이하여야 합니다.")
		String email,

		// 회원가입과 같은 규칙
		@NotBlank(message = "새 비밀번호를 입력해 주세요.")
		@Pattern(regexp = "^[\\x21-\\x7E]{8,64}$", message = "비밀번호는 공백 없이 영문·숫자·특수문자 8~64자여야 합니다.")
		String newPassword) {

	@Override
	public String toString() {
		return "PasswordResetIdentityRequest[email=" + email + ", newPassword=****]";
	}
}
