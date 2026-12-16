package com.example.shopping.domain.notification.service;

import java.util.List;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.example.shopping.domain.notification.entity.PushToken;
import com.example.shopping.domain.notification.push.PushMessage;
import com.example.shopping.domain.notification.push.PushResult;
import com.example.shopping.domain.notification.push.PushSender;
import com.example.shopping.domain.notification.repository.PushTokenRepository;
import com.example.shopping.global.monitoring.MdcTaskDecorator;

import lombok.extern.slf4j.Slf4j;

/**
 * 회원의 기기로 앱 푸시를 보낸다. 알릴 일이 생긴 트랜잭션이 커밋된 뒤 따로 보내, FCM이 느리거나 실패해도 원래 작업에 영향이 없다.
 * 실패한 푸시는 다시 보내지 않는다(알림함에는 남아 있다). 앱이 지워져 무효가 된 토큰은 지운다.
 */
@Slf4j
@Component
public class PushDispatcher implements DisposableBean {

	private final PushTokenRepository pushTokenRepository;
	private final PushSender pushSender;
	private final ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

	public PushDispatcher(PushTokenRepository pushTokenRepository, PushSender pushSender) {
		this.pushTokenRepository = pushTokenRepository;
		this.pushSender = pushSender;
		executor.setThreadNamePrefix("push-");
		executor.setTaskDecorator(new MdcTaskDecorator());
		executor.setCorePoolSize(2);
		executor.setMaxPoolSize(4);
		executor.setQueueCapacity(500);
		executor.initialize();
	}

	/** 호출한 트랜잭션이 커밋되면 보낸다. 롤백되면 보내지 않는다. FCM 키가 없으면 아무것도 하지 않는다. */
	public void dispatchAfterCommit(Long memberId, PushMessage message) {
		if (!pushSender.isConfigured()) {
			return;
		}
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					dispatchLater(memberId, message);
				}
			});
		} else {
			dispatchLater(memberId, message);
		}
	}

	/**
	 * 회원의 모든 기기로 보낸다.
	 *
	 * @return 보낸 기기 수
	 */
	public int send(Long memberId, PushMessage message) {
		if (!pushSender.isConfigured()) {
			return 0;
		}
		List<PushToken> tokens = pushTokenRepository.findByMemberId(memberId);
		int sent = 0;
		for (PushToken token : tokens) {
			PushResult result = pushSender.send(token.getToken(), message);
			if (result == PushResult.SENT) {
				sent++;
			} else if (result == PushResult.INVALID_TOKEN) {
				pushTokenRepository.deleteById(token.getId());
				log.info("무효가 된 앱 푸시 기기를 지웠습니다: pushTokenId={}", token.getId());
			}
		}
		return sent;
	}

	private void dispatchLater(Long memberId, PushMessage message) {
		try {
			executor.execute(() -> {
				try {
					send(memberId, message);
				} catch (RuntimeException e) {
					log.warn("앱 푸시를 보내지 못했습니다: memberId={}", memberId, e);
				}
			});
		} catch (TaskRejectedException e) {
			log.warn("앱 푸시 대기열이 가득 차 보내지 않았습니다: memberId={}", memberId);
		}
	}

	@Override
	public void destroy() {
		executor.shutdown();
	}
}
