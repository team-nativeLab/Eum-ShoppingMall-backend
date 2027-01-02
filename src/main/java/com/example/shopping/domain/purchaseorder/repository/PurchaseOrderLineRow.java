package com.example.shopping.domain.purchaseorder.repository;

import java.time.LocalDateTime;

import com.example.shopping.domain.order.entity.OrderItemStatus;
import com.example.shopping.domain.order.entity.OrderStatus;
import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryFailure;
import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryStatus;

/**
 * 발주 관리가 읽는 주문 품목 한 줄. 발주처는 지금 상품에 연결된 발주처다(주문 시점 스냅샷은 두지 않는다).
 *
 * @param itemId      주문 품목 ID
 * @param orderId     주문 ID
 * @param orderNo     주문번호
 * @param orderedAt   주문 시각(주문 생성 시각)
 * @param orderStatus 주문 상태
 * @param productName 주문 시점 상품명
 * @param optionName  주문 시점 옵션명
 * @param quantity    수량
 * @param itemStatus  품목 상태. 취소한 품목(CANCELED)은 발주하지 않는다.
 * @param sentAt      발주를 보낸 시각. 보내기 전이면 null
 * @param supplierId  상품의 발주처 ID. 없으면 null
 * @param deliveryStatus  서버가 보낸 상태(#314). 보내려 한 적이 없으면 null(아래 네 값도 null)
 * @param attemptCount    보내 본 횟수
 * @param lastAttemptedAt 마지막으로 보내 본 시각
 * @param failureReason   보내지 못한 이유
 * @param deliveryNo      마지막 발주번호
 */
public record PurchaseOrderLineRow(
		Long itemId,
		Long orderId,
		String orderNo,
		LocalDateTime orderedAt,
		OrderStatus orderStatus,
		String productName,
		String optionName,
		int quantity,
		OrderItemStatus itemStatus,
		LocalDateTime sentAt,
		Long supplierId,
		PurchaseDeliveryStatus deliveryStatus,
		Integer attemptCount,
		LocalDateTime lastAttemptedAt,
		PurchaseDeliveryFailure failureReason,
		String deliveryNo) {
}
