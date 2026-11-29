package com.example.shopping.domain.member.dto.request;

import jakarta.validation.constraints.Size;

/**
 * 회원 탈퇴
 *
 * @param password     현재 비밀번호. 카카오·구글로만 가입해 비밀번호가 없는 계정은 보내지 않는다(#225).
 * @param reason       탈퇴 사유(#234, 50자 이하). 화면의 선택지 문구를 그대로 보낸다(예: 서비스 이용이 불편함). 없으면 생략
 * @param reasonDetail 사유 상세(#234, 500자 이하). 기타를 고르고 직접 쓴 글. 없으면 생략
 */
public record AccountWithdrawalRequest(
		@Size(max = 64) String password,

		@Size(max = 50, message = "탈퇴 사유는 50자 이하여야 합니다.")
		String reason,

		@Size(max = 500, message = "탈퇴 사유 상세는 500자 이하여야 합니다.")
		String reasonDetail) {

	@Override
	public String toString() {
		return "AccountWithdrawalRequest[password=****, reason=" + reason + "]";
	}
}
