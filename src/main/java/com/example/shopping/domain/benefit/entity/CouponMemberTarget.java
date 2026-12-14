package com.example.shopping.domain.benefit.entity;

/** 쿠폰을 받고 쓸 수 있는 회원(#283). 사업자 회원은 사업자 회원 신청을 관리자가 승인(APPROVED)한 회원이다. */
public enum CouponMemberTarget {
	/** 모든 회원 */
	ALL,
	/** 사업자 회원만 */
	BUSINESS,
	/** 사업자 회원이 아닌 회원만 */
	PERSONAL;

	/** 이 회원이 받고 쓸 수 있는지 */
	public boolean allows(boolean approvedBusiness) {
		return switch (this) {
			case ALL -> true;
			case BUSINESS -> approvedBusiness;
			case PERSONAL -> !approvedBusiness;
		};
	}
}
