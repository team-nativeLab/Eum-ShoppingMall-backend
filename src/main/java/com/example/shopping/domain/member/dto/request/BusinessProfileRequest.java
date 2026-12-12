package com.example.shopping.domain.member.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 사업자 회원 신청·수정(#283). 사업자등록증의 내용을 적는다. 사업자등록번호의 검증 숫자가 맞지 않으면
 * 400(BUSINESS_REGISTRATION_NUMBER_INVALID)
 *
 * @param businessRegistrationNumber 사업자등록번호(000-00-00000, 하이픈 없이 10자리도 됨)
 * @param companyName                상호(100자 이하)
 * @param representative             대표자 이름(50자 이하)
 */
public record BusinessProfileRequest(
		@NotBlank(message = "사업자등록번호를 입력해 주세요.")
		@Pattern(regexp = "^\\d{3}-?\\d{2}-?\\d{5}$", message = "사업자등록번호는 000-00-00000 형식입니다.")
		String businessRegistrationNumber,

		@NotBlank(message = "상호를 입력해 주세요.")
		@Size(max = 100, message = "상호는 100자 이하로 입력해 주세요.")
		String companyName,

		@NotBlank(message = "대표자 이름을 입력해 주세요.")
		@Size(max = 50, message = "대표자 이름은 50자 이하로 입력해 주세요.")
		String representative) {

	/** 사업자등록번호·대표자 이름은 로그에 남기지 않는다. */
	@Override
	public String toString() {
		return "BusinessProfileRequest[businessRegistrationNumber=****, companyName=" + companyName
				+ ", representative=****]";
	}
}
