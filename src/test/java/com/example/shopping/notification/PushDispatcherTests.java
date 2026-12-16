package com.example.shopping.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.shopping.domain.notification.entity.PushPlatform;
import com.example.shopping.domain.notification.entity.PushToken;
import com.example.shopping.domain.notification.push.PushMessage;
import com.example.shopping.domain.notification.push.PushResult;
import com.example.shopping.domain.notification.push.PushSender;
import com.example.shopping.domain.notification.repository.PushTokenRepository;
import com.example.shopping.domain.notification.service.PushDispatcher;

/** 회원의 모든 기기로 보내고, 무효가 된 토큰은 지운다. */
class PushDispatcherTests {

	private static final PushMessage MESSAGE = new PushMessage("ORDER_SHIPPED", "제목", "내용", null);

	@Test
	void 모든_기기로_보내고_무효_토큰만_지운다() {
		PushTokenRepository repository = mock(PushTokenRepository.class);
		PushSender sender = mock(PushSender.class);
		when(sender.isConfigured()).thenReturn(true);
		when(repository.findByMemberId(7L)).thenReturn(List.of(token(1L, "live"), token(2L, "stale"), token(3L, "down")));
		when(sender.send(eq("live"), any())).thenReturn(PushResult.SENT);
		when(sender.send(eq("stale"), any())).thenReturn(PushResult.INVALID_TOKEN);
		when(sender.send(eq("down"), any())).thenReturn(PushResult.FAILED);
		PushDispatcher dispatcher = new PushDispatcher(repository, sender);

		assertThat(dispatcher.send(7L, MESSAGE)).isEqualTo(1);
		verify(repository).deleteById(2L);
		verify(repository, never()).deleteById(1L);
		verify(repository, never()).deleteById(3L);
		dispatcher.destroy();
	}

	@Test
	void FCM_키가_없으면_기기를_찾지도_않는다() {
		PushTokenRepository repository = mock(PushTokenRepository.class);
		PushSender sender = mock(PushSender.class);
		PushDispatcher dispatcher = new PushDispatcher(repository, sender);

		assertThat(dispatcher.send(7L, MESSAGE)).isZero();
		dispatcher.dispatchAfterCommit(7L, MESSAGE);
		verify(repository, never()).findByMemberId(any());
		dispatcher.destroy();
	}

	private static PushToken token(Long id, String value) {
		PushToken token = PushToken.of(7L, "device-" + id, PushPlatform.ANDROID, value, LocalDateTime.now());
		ReflectionTestUtils.setField(token, "id", id);
		return token;
	}
}
