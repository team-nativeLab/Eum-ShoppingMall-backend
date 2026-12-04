package com.example.shopping.domain.claim.entity;

import java.util.EnumSet;
import java.util.Set;

/** 신청 처리 상태(#258). 접수 → 처리 중 → 완료, 또는 거절. 완료·거절은 바뀌지 않는다. */
public enum ClaimStatus {
	/** 접수 */
	REQUESTED,
	/** 처리 중(회수·검수 등) */
	PROCESSING,
	/** 완료 */
	COMPLETED,
	/** 거절 */
	REJECTED;

	/** 처리가 끝나지 않은 상태. 주문마다 이런 신청은 하나만 둔다. */
	public static final Set<ClaimStatus> ACTIVE = EnumSet.of(REQUESTED, PROCESSING);

	public boolean isActive() {
		return ACTIVE.contains(this);
	}
}
