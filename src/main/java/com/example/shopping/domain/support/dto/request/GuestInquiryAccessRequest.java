package com.example.shopping.domain.support.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 비회원 문의 조회·취소(#303)
 *
 * @param inquiryId 문의번호. 접수 응답의 id
 * @param password  접수할 때 guestPassword로 정한 비밀번호
 */
public record GuestInquiryAccessRequest(
		@NotNull(message = "문의번호를 입력해 주세요.")
		Long inquiryId,

		@NotBlank(message = "비밀번호를 입력해 주세요.")
		@Size(max = 64, message = "비밀번호는 64자 이하여야 합니다.")
		String password) {

	/** 요청 객체가 로그에 찍히더라도 비밀번호는 남지 않게 한다. */
	@Override
	public String toString() {
		return "GuestInquiryAccessRequest[inquiryId=" + inquiryId + ", password=****]";
	}
}
