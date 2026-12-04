package com.example.shopping.domain.claim.entity;

import java.util.EnumSet;
import java.util.Set;

/** 신청 처리 상태(#258). 접수 → 처리 중 → 완료, 또는 거절·철회(접수에서 고객이). 완료·거절·철회는 바뀌지 않는다. */
public enum ClaimStatus {
	/** 접수 */
	REQUESTED,
	/** 처리 중(회수·검수 등) */
	PROCESSING,
	/** 완료 */
	COMPLETED,
	/** 거절 */
	REJECTED,
	/** 철회(고객이 접수 상태에서 취소) */
	WITHDRAWN;

	/** 처리가 끝나지 않은 상태. 주문마다 이런 신청은 하나만 둔다. */
	public static final Set<ClaimStatus> ACTIVE = EnumSet.of(REQUESTED, PROCESSING);

	public boolean isActive() {
		return ACTIVE.contains(this);
	}
}
