package com.example.shopping.domain.purchaseorder.dto.response;

import java.time.OffsetDateTime;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 발주 전송 표시 결과. 같은 요청을 다시 보내도 이미 보낸 라인은 skipped(ALREADY_SENT)로 세고 다시 보내지 않는다.
 *
 * @param updated      이번 요청으로 보낸 것으로 기록한 라인 수
 * @param skipped      건너뛴 라인 수(skippedLines의 개수)
 * @param sentAt       이번 요청에서 기록한 발주 전송 시각. 기록한 라인이 없으면 null
 * @param updatedLines 이번에 기록한 라인 키
 * @param skippedLines 건너뛴 라인 키와 이유
 */
public record PurchaseOrderMarkSentResponse(
		int updated,
		int skipped,
		OffsetDateTime sentAt,
		List<SentLine> updatedLines,
		List<SkippedLine> skippedLines) {

	/**
	 * 이번 요청으로 보낸 것으로 기록한 라인
	 *
	 * @param orderId   주문 ID
	 * @param lineIndex 주문 안의 라인 번호
	 */
	@Schema(name = "PurchaseOrderSentLine")
	public record SentLine(Long orderId, int lineIndex) {
	}

	/**
	 * 건너뛴 라인과 이유
	 *
	 * @param orderId   주문 ID
	 * @param lineIndex 주문 안의 라인 번호
	 * @param reason    ALREADY_SENT(이미 보냄), NOT_WAITING(결제완료·상품준비중이 아니거나 취소한 품목), SUPPLIER_UNASSIGNED(상품에
	 *                  발주처가 없음), SUPPLIER_MISMATCH(요청한 발주처의 라인이 아님), NOT_FOUND(없는 주문·라인)
	 */
	@Schema(name = "PurchaseOrderSkippedLine")
	public record SkippedLine(Long orderId, int lineIndex, SkipReason reason) {
	}

	/** 건너뛴 이유 */
	public enum SkipReason {
		ALREADY_SENT, NOT_WAITING, SUPPLIER_UNASSIGNED, SUPPLIER_MISMATCH, NOT_FOUND
	}
}
