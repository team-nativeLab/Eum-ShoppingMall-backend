package com.example.shopping.domain.purchaseorder.dto.response;

import java.time.OffsetDateTime;

import com.example.shopping.domain.purchaseorder.entity.PurchaseOrderStatus;
import com.example.shopping.domain.purchaseorder.entity.PurchaseStage;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 발주 관리의 주문 라인 한 줄(주문 품목 하나). orderId와 lineIndex가 라인 키이며 발주 전송(mark-sent)에 그대로 보낸다.
 * 시각은 서버 시간대(Asia/Seoul) 오프셋을 붙인 ISO 8601이다(예: 2026-12-07T10:00:00+09:00).
 *
 * @param orderId       주문 ID
 * @param lineIndex     주문 안의 라인 번호(0부터). 주문 상세 items의 순서(품목 등록 순)와 같다.
 * @param orderNumber   주문번호
 * @param orderedAt     주문 시각
 * @param productName   주문 시점 상품명
 * @param optionName    주문 시점 옵션명(발주에 필요한 사이즈·색상 등)
 * @param quantity      수량
 * @param orderStatus   주문 상태(paid, preparing, shipping, delivered)
 * @param sentAt        발주를 보낸 시각. 보내기 전이면 null
 * @param purchaseStage 발주 단계(waiting, sent, shipping, delivered)
 */
public record PurchaseOrderLineResponse(
		Long orderId,
		int lineIndex,
		String orderNumber,
		OffsetDateTime orderedAt,
		String productName,
		String optionName,
		int quantity,
		@Schema(type = "string", allowableValues = { "paid", "preparing", "shipping", "delivered" })
		PurchaseOrderStatus orderStatus,
		OffsetDateTime sentAt,
		@Schema(type = "string", allowableValues = { "waiting", "sent", "shipping", "delivered" })
		PurchaseStage purchaseStage) {
}
