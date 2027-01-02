package com.example.shopping.domain.purchaseorder.service;

import java.time.Duration;
import java.time.LocalDateTime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.shopping.global.scheduling.ScheduledJobRunner;

import lombok.RequiredArgsConstructor;

/** 마감이 지난 발주를 5분마다 발주처에 보낸다(#314). 여러 서버에서 동시에 돌지 않게 DB 잠금을 쓴다. */
@Component
@RequiredArgsConstructor
class PurchaseOrderAutoSendScheduler {

	static final String JOB_NAME = "sendDuePurchaseOrders";
	private static final Duration JOB_TIME_LIMIT = Duration.ofMinutes(4);
	// 메일 한 건은 연결·응답·쓰기 5초 제한이 있어, 마지막 한 건과 DB 작업을 넉넉히 덮는다.
	private static final Duration LOCK_DURATION = Duration.ofMinutes(10);

	private final PurchaseOrderDispatcher dispatcher;
	private final ScheduledJobRunner jobRunner;

	@Value("${app.purchase-order.auto-send-enabled}")
	private boolean enabled;

	@Scheduled(initialDelay = 60_000, fixedDelay = 300_000)
	void sendDuePurchaseOrders() {
		if (!enabled) {
			return;
		}
		jobRunner.run(JOB_NAME, LOCK_DURATION, (stats, owner) -> {
			PurchaseOrderDispatcher.Summary summary = dispatcher.sendDue(LocalDateTime.now(),
					() -> stats.timeLimitReached(JOB_TIME_LIMIT));
			stats.processed(summary.sent());
			for (int i = 0; i < summary.failed(); i++) {
				stats.failed();
			}
		});
	}
}
