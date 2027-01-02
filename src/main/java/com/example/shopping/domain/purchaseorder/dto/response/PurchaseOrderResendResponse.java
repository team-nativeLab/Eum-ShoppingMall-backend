package com.example.shopping.domain.purchaseorder.dto.response;

import java.time.OffsetDateTime;
import java.util.List;

import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryFailure;
import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryStatus;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 발주 재전송 결과(#314). 보내지 못해도 200이고 deliveryStatus와 failureReason으로 알려 준다.
 *
 * @param deliveryStatus 보낸 결과(sent: 보냄, failed: 보내지 못함, unknown: 갔는지 알 수 없음). 보낼 라인이 없었으면 null
 * @param failureReason  보내지 못한 이유(발주 목록의 lines[].failureReason과 같은 값). 보냈거나 보낼 라인이 없었으면 null
 * @param deliveryNumber 발주서에 적은 발주번호. 보내 보지 않았으면 null
 * @param sentAt         보낸 시각. 보내지 못했으면 null
 * @param attempted      보내려 한 라인 수(lines의 개수)
 * @param skipped        건너뛴 라인 수(skippedLines의 개수)
 * @param lines          보내려 한 라인 키. deliveryStatus는 이 라인들의 결과다.
 * @param skippedLines   건너뛴 라인 키와 이유
 */
public record PurchaseOrderResendResponse(
		@Schema(type = "string", allowableValues = { "sent", "failed", "unknown" })
		PurchaseDeliveryStatus deliveryStatus,
		PurchaseDeliveryFailure failureReason,
		String deliveryNumber,
		OffsetDateTime sentAt,
		int attempted,
		int skipped,
		List<AttemptedLine> lines,
		List<SkippedLine> skippedLines) {

	/**
	 * 이번 요청으로 보내려 한 라인
	 *
	 * @param orderId   주문 ID
	 * @param lineIndex 주문 안의 라인 번호
	 */
	@Schema(name = "PurchaseOrderResendLine")
	public record AttemptedLine(Long orderId, int lineIndex) {
	}

	/**
	 * 건너뛴 라인과 이유
	 *
	 * @param orderId   주문 ID
	 * @param lineIndex 주문 안의 라인 번호
	 * @param reason    ALREADY_SENT(이미 보냄), IN_PROGRESS(지금 보내는 중), CONFIRMATION_REQUIRED(갔는지 알 수 없어 발주처에 확인한 뒤
	 *                  confirmedNotReceived를 true로 보내야 함), NOT_FAILED(아직 보내 보지 않아 마감 때 자동으로 보냄),
	 *                  NOT_WAITING(결제완료·상품준비중이 아니거나 취소한 품목), SUPPLIER_UNASSIGNED(상품에 발주처가 없음),
	 *                  SUPPLIER_MISMATCH(요청한 발주처의 라인이 아님), NOT_FOUND(없는 주문·라인)
	 */
	@Schema(name = "PurchaseOrderResendSkippedLine")
	public record SkippedLine(Long orderId, int lineIndex, ResendSkipReason reason) {
	}

	/** 건너뛴 이유 */
	public enum ResendSkipReason {
		ALREADY_SENT, IN_PROGRESS, CONFIRMATION_REQUIRED, NOT_FAILED, NOT_WAITING, SUPPLIER_UNASSIGNED,
		SUPPLIER_MISMATCH, NOT_FOUND
	}
}
