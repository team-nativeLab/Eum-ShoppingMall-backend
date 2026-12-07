package com.example.shopping.domain.cart.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.shopping.domain.cart.repository.CartItemIdempotencyRepository;
import com.example.shopping.global.scheduling.ScheduledJobRunner;

import lombok.RequiredArgsConstructor;

/** 보관 기간(24시간)이 지난 장바구니 담기 재전송 기록을 작은 묶음으로 정리한다. */
@Component
@RequiredArgsConstructor
public class CartItemIdempotencyCleaner {

	private static final String JOB_NAME = "purgeCartItemIdempotency";
	private static final int BATCH_SIZE = 500;
	private static final Duration LOCK_DURATION = Duration.ofMinutes(10);
	private static final Duration TIME_LIMIT = Duration.ofMinutes(3);

	private final CartItemIdempotencyRepository repository;
	private final ScheduledJobRunner jobRunner;

	@Scheduled(cron = "0 40 4 * * *", zone = "Asia/Seoul")
	public void purgeExpired() {
		jobRunner.run(JOB_NAME, LOCK_DURATION, (stats, owner) -> {
			LocalDateTime cutoff = LocalDateTime.now().minus(CartService.IDEMPOTENCY_RETENTION);
			while (!stats.timeLimitReached(TIME_LIMIT)) {
				List<Long> ids = repository.findIdsCreatedBefore(cutoff, PageRequest.of(0, BATCH_SIZE));
				if (ids.isEmpty()) {
					return;
				}
				stats.processed(repository.deleteBatchByIds(ids));
			}
		});
	}
}
