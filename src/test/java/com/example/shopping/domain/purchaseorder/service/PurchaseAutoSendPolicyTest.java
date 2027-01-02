package com.example.shopping.domain.purchaseorder.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.shopping.domain.order.entity.OrderItemStatus;
import com.example.shopping.domain.order.entity.OrderStatus;
import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryFailure;
import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryStatus;
import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow;

/** 자동으로 보낼 라인을 고르는 규칙(#314) */
class PurchaseAutoSendPolicyTest {

	private static final LocalDateTime ORDERED = LocalDateTime.of(2026, 12, 1, 10, 0);
	private static final LocalDateTime CLOSES = ORDERED.plusDays(2);

	@Test
	void 마감_시각부터_그때까지_모인_라인을_모두_보낸다() {
		List<PurchaseOrderLineRow> lines = List.of(untried(2, CLOSES.minusMinutes(1)), untried(1, ORDERED));

		assertThat(PurchaseAutoSendPolicy.due(lines, 2, CLOSES.minusNanos(1))).isEmpty();
		assertThat(PurchaseAutoSendPolicy.due(lines, 2, CLOSES)).extracting(PurchaseOrderLineRow::itemId)
				.containsExactly(1L, 2L);
		assertThat(PurchaseAutoSendPolicy.due(List.of(), 2, CLOSES)).isEmpty();
	}

	@Test
	void 보내는_중이거나_결과를_모르거나_세_번_실패한_라인은_보내지_않고_새_라인의_마감도_앞당기지_않는다() {
		PurchaseOrderLineRow fresh = untried(9, CLOSES);
		List<PurchaseOrderLineRow> lines = List.of(
				tried(1, PurchaseDeliveryStatus.SENDING, 1, null, CLOSES),
				tried(2, PurchaseDeliveryStatus.UNKNOWN, 1, PurchaseDeliveryFailure.RESULT_UNKNOWN, CLOSES),
				tried(3, PurchaseDeliveryStatus.FAILED, 3, PurchaseDeliveryFailure.SEND_REJECTED, CLOSES),
				tried(4, PurchaseDeliveryStatus.SENT, 1, null, CLOSES), fresh);

		assertThat(PurchaseAutoSendPolicy.due(lines, 2, CLOSES.plusDays(1))).isEmpty();
		assertThat(PurchaseAutoSendPolicy.due(lines, 2, CLOSES.plusDays(2))).containsExactly(fresh);
	}

	@Test
	void 거절된_라인은_10분_뒤에_같은_발주처의_다른_라인과_함께_다시_보낸다() {
		List<PurchaseOrderLineRow> lines = List.of(
				tried(1, PurchaseDeliveryStatus.FAILED, 2, PurchaseDeliveryFailure.SEND_REJECTED, CLOSES),
				untried(2, ORDERED));

		assertThat(PurchaseAutoSendPolicy.due(lines, 2, CLOSES.plusMinutes(9))).isEmpty();
		assertThat(PurchaseAutoSendPolicy.due(lines, 2, CLOSES.plusMinutes(10))).hasSize(2);
	}

	@Test
	void 설정이_없어_막힌_라인은_기다리지_않는다() {
		PurchaseOrderLineRow blocked = tried(1, PurchaseDeliveryStatus.FAILED, 0,
				PurchaseDeliveryFailure.FAX_NOT_CONFIGURED, null);

		assertThat(PurchaseAutoSendPolicy.due(List.of(blocked), 2, CLOSES)).containsExactly(blocked);
	}

	private static PurchaseOrderLineRow untried(long itemId, LocalDateTime orderedAt) {
		return new PurchaseOrderLineRow(itemId, itemId, "PO-" + itemId, orderedAt, OrderStatus.PAID, "상품", "옵션", 1,
				OrderItemStatus.ORDERED, null, 1L, null, null, null, null, null);
	}

	private static PurchaseOrderLineRow tried(long itemId, PurchaseDeliveryStatus status, int attemptCount,
			PurchaseDeliveryFailure reason, LocalDateTime lastAttemptedAt) {
		return new PurchaseOrderLineRow(itemId, itemId, "PO-" + itemId, ORDERED, OrderStatus.PAID, "상품", "옵션", 1,
				OrderItemStatus.ORDERED, null, 1L, status, attemptCount, lastAttemptedAt, reason, "PO-TEST");
	}
}
