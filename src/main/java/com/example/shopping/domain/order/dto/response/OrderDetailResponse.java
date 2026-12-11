package com.example.shopping.domain.order.dto.response;

import java.time.LocalDateTime;
import java.util.List;

import com.example.shopping.domain.order.dto.response.AdminOrderDetailResponse.AddressResponse;
import com.example.shopping.domain.order.dto.response.AdminOrderDetailResponse.ItemResponse;
import com.example.shopping.domain.order.dto.response.AdminOrderDetailResponse.PaymentResponse;
import com.example.shopping.domain.order.entity.Order;
import com.example.shopping.domain.order.entity.OrderStatus;
import com.example.shopping.domain.payment.entity.Payment;
import com.example.shopping.domain.payment.entity.PaymentStatus;

/**
 * 고객용 주문 상세. payment는 결제 전이면 null. 결제 대기 중에는 status로 결제 결과를 확인(폴링)한다.
 *
 * @param orderNo         주문번호
 * @param status          주문 상태. PENDING(결제 전), PAYMENT_PROCESSING(결제 확인 중), WAITING_DEPOSIT(입금 대기), PAID(결제 완료),
 *                        PREPARING(상품 준비중), CANCEL_REQUESTED(취소 처리 중), SHIPPED(배송중), DELIVERED(배송완료), CANCELED(취소),
 *                        EXPIRED(결제 기한 만료)
 * @param orderName       주문명(예: 안전모 외 2건)
 * @param itemAmount      상품 금액 합계(원)
 * @param discountAmount  할인 합계(원, #256, #283) = couponDiscountAmount + businessDiscountAmount + firstPurchaseDiscountAmount.
 *                        할인이 없으면 0
 * @param pointsUsed      쓴 적립금(원, #256). 쓰지 않았으면 0
 * @param shippingFee     배송비(원)
 * @param remoteAreaFee   shippingFee에 들어 있는 제주·도서산간 추가 배송비(원, #254). 없으면 0
 * @param totalAmount     결제 금액(원) = itemAmount - discountAmount - pointsUsed + shippingFee
 * @param shippingAddress 배송지
 * @param courier         택배사. 발송 전이면 null
 * @param trackingNumber  송장번호. 발송 전이면 null
 * @param items           주문 품목
 * @param payment         최근 결제. 결제 전이면 null
 * @param createdAt       주문 시각
 * @param paidAt          결제 완료 시각. 결제 전이면 null
 * @param expiresAt       이 시각까지 결제하지 않으면 주문이 만료된다.
 * @param cancellable     지금 고객이 취소할 수 있는지(#231). 결제 완료(PAID)·상품 준비중(PREPARING)이면 true
 * @param refundAccountRequired 취소할 때 환불 계좌(refundAccount)를 보내야 하는지(#241). 가상계좌로 입금까지 끝난 주문이면 true
 * @param couponDiscountAmount        쿠폰 할인(원, #283). 상품 쿠폰과 주문 쿠폰을 더한 값
 * @param businessDiscountAmount      사업자 회원 할인(원, #283)
 * @param firstPurchaseDiscountAmount 첫 구매 할인(원, #283)
 */
public record OrderDetailResponse(
		String orderNo,
		OrderStatus status,
		String orderName,
		long itemAmount,
		long discountAmount,
		long pointsUsed,
		long shippingFee,
		long remoteAreaFee,
		long totalAmount,
		AddressResponse shippingAddress,
		String courier,
		String trackingNumber,
		List<ItemResponse> items,
		PaymentResponse payment,
		LocalDateTime createdAt,
		LocalDateTime paidAt,
		LocalDateTime expiresAt,
		boolean cancellable,
		boolean refundAccountRequired,
		long couponDiscountAmount,
		long businessDiscountAmount,
		long firstPurchaseDiscountAmount) {

	public static OrderDetailResponse of(Order order, Payment payment) {
		return new OrderDetailResponse(order.getOrderNo(), order.getStatus(), order.getOrderName(),
				order.getItemAmount(), order.getDiscountAmount(), order.getPointsUsed(), order.getShippingFee(),
				order.getRemoteAreaFee(),
				order.getTotalAmount(),
				AddressResponse.from(order.getShippingAddress()), order.getCourier(), order.getTrackingNumber(),
				order.getItems().stream().map(ItemResponse::from).toList(), PaymentResponse.from(payment),
				order.getCreatedAt(), order.getPaidAt(), order.getExpiresAt(),
				OrderStatus.CUSTOMER_CANCELLABLE.contains(order.getStatus()),
				payment != null && payment.isVirtualAccount() && payment.getStatus() == PaymentStatus.DONE,
				order.getCouponDiscountAmount(), order.getBusinessDiscountAmount(),
				order.getFirstPurchaseDiscountAmount());
	}
}
