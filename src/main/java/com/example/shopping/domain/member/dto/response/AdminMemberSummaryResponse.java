package com.example.shopping.domain.member.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.member.entity.BusinessStatus;
import com.example.shopping.domain.member.entity.Member;
import com.example.shopping.domain.member.entity.MemberRole;
import com.example.shopping.domain.member.entity.MemberStatus;

/**
 * 목록에는 연락처를 싣지 않는다. 연락처는 상세 조회에서만 내려준다.
 *
 * @param id        회원 ID
 * @param email     이메일
 * @param name      이름
 * @param role      권한. USER(회원), ADMIN(관리자), SUPER_ADMIN(최고 관리자)
 * @param status    상태. ACTIVE(정상), SUSPENDED(정지), WITHDRAWN(탈퇴)
 * @param createdAt 가입 시각
 * @param withdrawnAt 탈퇴 시각(#231). 탈퇴하지 않았으면 null
 * @param businessStatus 사업자 회원 신청 상태(#283). PENDING(확인 중), APPROVED(승인), REJECTED(반려). 신청하지 않았으면 null
 */
public record AdminMemberSummaryResponse(Long id, String email, String name, MemberRole role, MemberStatus status,
		LocalDateTime createdAt, LocalDateTime withdrawnAt, BusinessStatus businessStatus) {

	public static AdminMemberSummaryResponse from(Member member) {
		return new AdminMemberSummaryResponse(member.getId(), member.getEmail(), member.getName(), member.getRole(),
				member.getStatus(), member.getCreatedAt(), member.getWithdrawnAt(), member.getBusinessStatus());
	}
}
