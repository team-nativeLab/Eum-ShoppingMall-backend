package com.example.shopping.domain.benefit.dto.request;

import jakarta.validation.constraints.NotNull;

/**
 * 쿠폰 사용 설정 변경(#283). 모든 값을 보낸다.
 *
 * @param allowProductAndOrderCoupon 상품 쿠폰과 주문 쿠폰을 한 주문에 함께 쓸 수 있는지. false면 함께 고른 주문은
 *                                   409(COUPON_NOT_COMBINABLE)
 * @param allowCouponWithPoints      쿠폰과 적립금을 한 주문에 함께 쓸 수 있는지. false면 함께 쓴 주문은
 *                                   409(COUPON_WITH_POINTS_NOT_ALLOWED)
 * @param restoreOnCancel            결제한 주문을 모두 취소하면 쓴 쿠폰을 돌려주는지. 결제 전에 끝난 주문은 늘 돌려준다
 * @param restoreOnFullReturn        주문 상품을 모두 반품하면 쓴 쿠폰을 돌려주는지. 일부 반품은 돌려주지 않는다
 */
public record CouponPolicyRequest(
		@NotNull(message = "상품 쿠폰과 주문 쿠폰 함께 쓰기를 골라 주세요.")
		Boolean allowProductAndOrderCoupon,

		@NotNull(message = "쿠폰과 적립금 함께 쓰기를 골라 주세요.")
		Boolean allowCouponWithPoints,

		@NotNull(message = "취소할 때 쿠폰 돌려주기를 골라 주세요.")
		Boolean restoreOnCancel,

		@NotNull(message = "모두 반품할 때 쿠폰 돌려주기를 골라 주세요.")
		Boolean restoreOnFullReturn) {
}
