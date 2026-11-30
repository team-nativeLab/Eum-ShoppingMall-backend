package com.example.shopping.domain.member.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 휴대폰 본인인증 결과로 하는 요청(#239)
 *
 * @param identityVerificationId 포트원 SDK(PortOne.requestIdentityVerification)에 넘긴 본인인증 ID. 인증을 마친 뒤 10분 안에
 *                               한 번만 쓸 수 있다.
 */
public record IdentityVerificationRequest(
		@NotBlank(message = "휴대폰 본인인증을 해 주세요.")
		@Size(max = 100, message = "본인인증 정보가 올바르지 않습니다.")
		String identityVerificationId) {
}
