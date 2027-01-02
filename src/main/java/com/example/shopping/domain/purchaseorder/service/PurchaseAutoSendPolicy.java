package com.example.shopping.domain.purchaseorder.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryStatus;
import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow;

/**
 * 한 발주처의 수집 대상 라인 중 지금 자동으로 보낼 라인을 고른다(#314). 입력을 바꾸지 않는 순수 함수다.
 * <ul>
 * <li>아직 보내 보지 않은 라인과 보내지 못한 것이 확실한 라인(FAILED)만 보낸다. 보내는 중이거나 결과를 모르는 라인은 보내지 않는다.</li>
 * <li>{@link #MAX_ATTEMPTS}번 실패한 라인은 멈춘다. 관리자가 확인하고 다시 보낸다.</li>
 * <li>가장 이른 주문 시각 + 기한이 지나면 그때까지 모인 라인을 모두 함께 보낸다. 멈춘 라인은 새 라인의 마감을 앞당기지 않는다.</li>
 * <li>방금 실패한 라인이 기다리는 동안에는 같은 발주처의 다른 라인도 함께 기다려, 한 발주처에 나눠 보내지 않는다.</li>
 * </ul>
 */
final class PurchaseAutoSendPolicy {

	static final int MAX_ATTEMPTS = 3;
	static final Duration RETRY_WAIT = Duration.ofMinutes(10);

	private PurchaseAutoSendPolicy() {
	}

	/**
	 * @param lines        한 발주처의 수집 대상(waiting) 라인
	 * @param deadlineDays 발주처의 수집 마감 기한(일)
	 * @return 지금 보낼 라인(주문 시각·품목 ID 순). 없으면 빈 목록
	 */
	static List<PurchaseOrderLineRow> due(List<PurchaseOrderLineRow> lines, int deadlineDays, LocalDateTime now) {
		List<PurchaseOrderLineRow> sendable = lines.stream()
				.filter(PurchaseAutoSendPolicy::sendable)
				.sorted(Comparator.comparing(PurchaseOrderLineRow::orderedAt).thenComparing(PurchaseOrderLineRow::itemId))
				.toList();
		if (sendable.isEmpty() || sendable.stream().anyMatch(line -> waitingForRetry(line, now))) {
			return List.of();
		}
		LocalDateTime closesAt = sendable.get(0).orderedAt().plusHours(24L * deadlineDays);
		return now.isBefore(closesAt) ? List.of() : sendable;
	}

	private static boolean sendable(PurchaseOrderLineRow line) {
		return line.deliveryStatus() == null
				|| line.deliveryStatus() == PurchaseDeliveryStatus.FAILED && line.attemptCount() < MAX_ATTEMPTS;
	}

	/** 설정이나 연락처가 없어 막힌 라인은 기다리지 않는다. 채우면 다음 실행에 바로 보낸다. */
	private static boolean waitingForRetry(PurchaseOrderLineRow line, LocalDateTime now) {
		return line.failureReason() != null && !line.failureReason().isBlocked()
				&& now.isBefore(line.lastAttemptedAt().plus(RETRY_WAIT));
	}
}
