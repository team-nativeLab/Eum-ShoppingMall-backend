package com.example.shopping.domain.member.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.member.entity.BusinessRegistrationNumber;
import com.example.shopping.domain.member.entity.BusinessStatus;
import com.example.shopping.domain.member.entity.Member;

/**
 * 사업자 회원 신청(#283). 승인(APPROVED)한 회원에게만 사업자 회원 할인을 적용한다.
 *
 * @param status                     상태. PENDING(확인 중), APPROVED(승인), REJECTED(반려)
 * @param businessRegistrationNumber 사업자등록번호(000-00-00000)
 * @param companyName                상호
 * @param representative             대표자 이름
 * @param requestedAt                신청(마지막 수정) 시각
 * @param reviewedAt                 승인·반려 시각. 확인 중이면 null
 * @param rejectReason               반려 사유. 반려가 아니면 null
 */
public record BusinessProfileResponse(BusinessStatus status, String businessRegistrationNumber, String companyName,
		String representative, LocalDateTime requestedAt, LocalDateTime reviewedAt, String rejectReason) {

	/** 신청하지 않았으면 null */
	public static BusinessProfileResponse from(Member member) {
		if (member.getBusinessStatus() == null) {
			return null;
		}
		return new BusinessProfileResponse(member.getBusinessStatus(),
				BusinessRegistrationNumber.format(member.getBusinessRegistrationNumber()),
				member.getBusinessCompanyName(), member.getBusinessRepresentative(), member.getBusinessRequestedAt(),
				member.getBusinessReviewedAt(), member.getBusinessRejectReason());
	}
}
