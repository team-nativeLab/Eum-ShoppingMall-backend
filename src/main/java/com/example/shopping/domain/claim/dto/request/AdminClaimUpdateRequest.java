package com.example.shopping.domain.claim.dto.request;

import com.example.shopping.domain.claim.entity.ClaimStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/**
 * 관리자 신청 상태·메모·송장 변경(#258). 보낸 항목만 바꾼다.
 * 완료는 이 API가 아니라 POST /api/v1/admin/claims/{claimId}/complete로 한다(status COMPLETED면 400 CLAIM_COMPLETE_SEPARATELY).
 *
 * @param status    바꿀 상태. PROCESSING(처리 중, 접수에서만), REJECTED(거절, 접수·처리 중에서). 같은 상태면 그대로 둔다.
 *                  완료·거절된 신청이나 환불을 처리하고 있는 반품은 바꿀 수 없다(409).
 * @param adminMemo 고객에게 보이지 않는 내부 메모(2,000자 이하). 빈 문자열이면 지운다.
 * @param returnCourier          회수 택배사(50자 이하, 반품·교환만). 고객에게 보인다.
 * @param returnTrackingNumber   회수 송장번호(50자 이하, 반품·교환만)
 * @param exchangeCourier        교환 상품을 보낸 택배사(50자 이하, 교환만). 고객에게 보인다.
 * @param exchangeTrackingNumber 교환 상품 송장번호(50자 이하, 교환만)
 */
public record AdminClaimUpdateRequest(
		@Schema(allowableValues = { "PROCESSING", "REJECTED" })
		ClaimStatus status,

		@Size(max = 2000, message = "메모는 2,000자 이하여야 합니다.")
		String adminMemo,

		@Size(max = 50, message = "택배사는 50자 이하여야 합니다.")
		String returnCourier,

		@Size(max = 50, message = "송장번호는 50자 이하여야 합니다.")
		String returnTrackingNumber,

		@Size(max = 50, message = "택배사는 50자 이하여야 합니다.")
		String exchangeCourier,

		@Size(max = 50, message = "송장번호는 50자 이하여야 합니다.")
		String exchangeTrackingNumber) {
}
