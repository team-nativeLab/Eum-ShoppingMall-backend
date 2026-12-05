package com.example.shopping.domain.claim.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.shopping.domain.claim.entity.ClaimRefundStatus;
import com.example.shopping.domain.claim.repository.OrderClaimRepository;
import com.example.shopping.domain.payment.gateway.PgUnavailableException;
import com.example.shopping.global.scheduling.ScheduledJobRunner;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** PG 응답을 받지 못해 환불 확인 중에 멈춘 반품(#258)을 PG의 실제 잔액에 맞춘다. 여러 서버에서 동시에 돌지 않게 DB 잠금을 쓴다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ClaimRefundScheduler {

	static final String JOB_NAME = "reconcileClaimRefunds";
	private static final int PG_BATCH_SIZE = 10;
	private static final int STUCK_AFTER_MINUTES = 5;
	private static final Duration JOB_TIME_LIMIT = Duration.ofMinutes(8);
	// PG 호출은 연결 2초·응답 10초 제한이 있어, 한 번에 처리하는 양과 DB 작업을 넉넉히 덮는다.
	private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

	private final OrderClaimRepository orderClaimRepository;
	private final ClaimRefundService claimRefundService;
	private final ScheduledJobRunner jobRunner;

	@Scheduled(fixedDelay = 300_000)
	public void reconcileClaimRefunds() {
		jobRunner.run(JOB_NAME, LOCK_DURATION, (stats, owner) -> {
			LocalDateTime before = LocalDateTime.now().minusMinutes(STUCK_AFTER_MINUTES);
			List<Long> claimIds = orderClaimRepository.findStuckRefundIds(ClaimRefundStatus.REQUESTED, before,
					PageRequest.of(0, PG_BATCH_SIZE));
			for (Long claimId : claimIds) {
				if (stats.timeLimitReached(JOB_TIME_LIMIT)) {
					return;
				}
				try {
					claimRefundService.reconcile(claimId);
					stats.processed();
				} catch (PgUnavailableException e) {
					stats.failed();
					log.warn("신청 {} 환불 보정 실패. 다음 주기에 다시 시도합니다: {}", claimId, e.getMessage());
				} catch (RuntimeException e) {
					stats.failed();
					log.error("신청 {} 환불 보정 실패", claimId, e);
				}
			}
		});
	}
}
