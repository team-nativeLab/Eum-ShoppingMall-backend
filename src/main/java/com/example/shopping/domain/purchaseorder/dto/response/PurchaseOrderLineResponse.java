package com.example.shopping.domain.purchaseorder.dto.response;

import java.time.OffsetDateTime;

import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryFailure;
import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryStatus;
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
 * @param deliveryStatus  서버가 발주처에 보낸 결과(#314). sending(보내는 중), sent(보냄), failed(보내지 못함), unknown(갔는지 알 수 없어 발주처에
 *                        확인 필요). 서버가 보내려 한 적이 없거나 관리자가 직접 발주해 표시한 라인은 null
 * @param failureReason   보내지 못한 이유. EMAIL_NOT_CONFIGURED(서버에 메일 설정 없음), FAX_NOT_CONFIGURED(서버에 팩스 설정 없음),
 *                        ORDER_CONTACT_MISSING(발주처에 받을 이메일·팩스 번호 없음), SEND_REJECTED(메일 서버나 팩스 업체가 거절),
 *                        RESULT_UNKNOWN(응답이 끊겨 결과를 모름). 실패가 아니면 null
 * @param attemptCount    서버가 보내 본 횟수. 설정이 없어 보내 보지 못한 것은 세지 않는다.
 * @param lastAttemptedAt 마지막으로 보내 본 시각. 보내 본 적이 없으면 null
 * @param deliveryNumber  발주서에 적은 마지막 발주번호. 보내 본 적이 없으면 null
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
		PurchaseStage purchaseStage,
		@Schema(type = "string", allowableValues = { "sending", "sent", "failed", "unknown" })
		PurchaseDeliveryStatus deliveryStatus,
		PurchaseDeliveryFailure failureReason,
		int attemptCount,
		OffsetDateTime lastAttemptedAt,
		String deliveryNumber) {
}
