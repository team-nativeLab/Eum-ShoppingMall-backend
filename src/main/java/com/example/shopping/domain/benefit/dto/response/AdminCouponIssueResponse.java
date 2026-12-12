package com.example.shopping.domain.benefit.dto.response;

import java.util.List;

import com.example.shopping.domain.benefit.entity.CouponIssueSkipReason;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 관리자 쿠폰 발급 결과(#283)
 *
 * @param issuedCount 이번에 발급한 회원 수
 * @param skipped     발급하지 않은 회원과 까닭. 모두 발급했으면 빈 배열
 */
public record AdminCouponIssueResponse(int issuedCount, List<Skipped> skipped) {

	/**
	 * 발급하지 않은 회원
	 *
	 * @param memberId 회원 ID
	 * @param reason   까닭. ALREADY_ISSUED(이미 받음), MEMBER_NOT_FOUND(없는 회원), MEMBER_NOT_ACTIVE(정지·탈퇴),
	 *                 MEMBER_TARGET_MISMATCH(회원 유형이 맞지 않음), LIMIT_REACHED(발급 수량이 다 참)
	 */
	@Schema(name = "AdminCouponIssueSkipped")
	public record Skipped(Long memberId, CouponIssueSkipReason reason) {
	}
}
