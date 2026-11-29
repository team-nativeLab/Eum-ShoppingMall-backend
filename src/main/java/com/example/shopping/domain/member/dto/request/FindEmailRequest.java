package com.example.shopping.domain.member.dto.request;

import com.example.shopping.global.validation.ValidationPatterns;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 이메일(아이디) 찾기(#234)
 *
 * @param name  가입할 때 쓴 이름
 * @param phone 가입할 때 쓴 휴대폰 번호(예: 010-1234-5678, 하이픈은 생략 가능)
 */
public record FindEmailRequest(
		@NotBlank(message = "이름을 입력해 주세요.")
		@Size(max = 50, message = "이름은 50자 이하여야 합니다.")
		String name,

		@NotBlank(message = "휴대폰 번호를 입력해 주세요.")
		@Pattern(regexp = ValidationPatterns.PHONE, message = "연락처 형식이 올바르지 않습니다.")
		String phone) {

	@Override
	public String toString() {
		return "FindEmailRequest[name=****, phone=****]";
	}
}
