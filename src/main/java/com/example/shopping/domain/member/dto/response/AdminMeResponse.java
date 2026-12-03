package com.example.shopping.domain.member.dto.response;

import com.example.shopping.domain.member.entity.Member;
import com.example.shopping.domain.member.entity.MemberRole;
import com.example.shopping.domain.member.entity.MemberStatus;

/**
 * 지금 로그인한 관리자(#248). 관리자 화면의 세션 복원에 쓴다.
 *
 * @param id     회원 ID
 * @param email  이메일(로그인 식별자)
 * @param name   이름
 * @param role   권한. ADMIN(관리자), SUPER_ADMIN(최고 관리자: 역할 변경·OTP 초기화·감사 로그 조회까지)
 * @param status 계정 상태. 로그인 중인 관리자는 ACTIVE다.
 */
public record AdminMeResponse(Long id, String email, String name, MemberRole role, MemberStatus status) {

	public static AdminMeResponse from(Member member) {
		return new AdminMeResponse(member.getId(), member.getEmail(), member.getName(), member.getRole(),
				member.getStatus());
	}
}
