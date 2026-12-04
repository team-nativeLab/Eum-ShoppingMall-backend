package com.example.shopping.domain.order.dto.response;

import com.example.shopping.domain.order.entity.Order;

/**
 * 주문서 금액(#256). 주문하면 이 금액으로 주문이 만들어진다(그사이 가격·정책·쿠폰이 바뀌지 않았다면).
 *
 * @param itemAmount      상품 금액 합계(원)
 * @param discountAmount  쿠폰 할인(원). 쿠폰을 쓰지 않으면 0
 * @param shippingFee     배송비(원). 할인 전 상품 금액으로 무료배송을 정하고, 제주·도서산간 추가 배송비가 들어 있다
 * @param remoteAreaFee   shippingFee에 들어 있는 제주·도서산간 추가 배송비(원). 우편번호를 보내지 않았으면 0
 * @param pointsUsed      쓸 적립금(원)
 * @param totalAmount     결제 금액(원) = itemAmount - discountAmount - pointsUsed + shippingFee
 * @param pointBalance    보유 적립금(원)
 * @param maxUsablePoints 이 주문에 쓸 수 있는 최대 적립금(원, "모두 사용" 버튼용). 보유 적립금, 쿠폰 할인 후 상품 금액,
 *                        결제 금액이 100원 이상 남는 금액 중 가장 작은 값
 */
public record OrderPreviewResponse(long itemAmount, long discountAmount, long shippingFee, long remoteAreaFee,
		long pointsUsed, long totalAmount, long pointBalance, long maxUsablePoints) {

	/** 금액을 확정한(저장하지 않은) 주문으로 만든다. minPaymentAmount는 쿠폰·적립금을 쓴 주문의 최소 결제 금액 */
	public static OrderPreviewResponse of(Order order, long pointBalance, long minPaymentAmount) {
		long afterDiscount = order.getItemAmount() - order.getDiscountAmount();
		long keepPayable = afterDiscount + order.getShippingFee() - minPaymentAmount;
		long maxUsablePoints = Math.max(0, Math.min(pointBalance, Math.min(afterDiscount, keepPayable)));
		return new OrderPreviewResponse(order.getItemAmount(), order.getDiscountAmount(), order.getShippingFee(),
				order.getRemoteAreaFee(), order.getPointsUsed(), order.getTotalAmount(), pointBalance,
				maxUsablePoints);
	}
}
