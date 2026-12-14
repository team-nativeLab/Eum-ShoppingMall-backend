package com.example.shopping.domain.benefit.dto.response;

import com.example.shopping.domain.benefit.entity.CouponPolicy;

/**
 * 쿠폰 사용 설정(#283)
 *
 * @param allowProductAndOrderCoupon 상품 쿠폰과 주문 쿠폰을 한 주문에 함께 쓸 수 있는지
 * @param allowCouponWithPoints      쿠폰과 적립금을 한 주문에 함께 쓸 수 있는지
 * @param restoreOnCancel            결제한 주문을 모두 취소하면 쓴 쿠폰을 돌려주는지(결제 전에 끝난 주문은 늘 돌려준다)
 * @param restoreOnFullReturn        주문 상품을 모두 반품하면 쓴 쿠폰을 돌려주는지(일부 반품은 돌려주지 않는다)
 */
public record CouponPolicyResponse(boolean allowProductAndOrderCoupon, boolean allowCouponWithPoints,
		boolean restoreOnCancel, boolean restoreOnFullReturn) {

	public static CouponPolicyResponse from(CouponPolicy policy) {
		return new CouponPolicyResponse(policy.isAllowProductAndOrderCoupon(), policy.isAllowCouponWithPoints(),
				policy.isRestoreOnCancel(), policy.isRestoreOnFullReturn());
	}
}
