package com.example.shopping.domain.member.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 사업자 회원 승인·반려(#283)
 *
 * @param status 결과. APPROVED(승인) 또는 REJECTED(반려). 승인한 회원을 반려하면 사업자 회원 할인을 멈춘다
 * @param reason 반려 사유(200자 이하). REJECTED면 필수이고 회원의 내 정보에 보인다
 */
public record AdminBusinessReviewRequest(
		@NotBlank @Pattern(regexp = "APPROVED|REJECTED") String status,
		@Size(max = 200) String reason) {
	@Override
	public String toString() {
		return "AdminBusinessReviewRequest[status=" + status + ", reason=" + (reason == null ? "null" : "****") + "]";
	}
}
