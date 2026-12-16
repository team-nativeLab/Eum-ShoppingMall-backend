package com.example.shopping.notification;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.example.shopping.domain.claim.entity.ClaimType;
import com.example.shopping.domain.claim.entity.OrderClaim;
import com.example.shopping.domain.claim.repository.OrderClaimRepository;
import com.example.shopping.domain.history.entity.StatusHistoryTarget;
import com.example.shopping.domain.history.event.StatusChangedEvent;
import com.example.shopping.domain.notification.entity.MemberNotificationType;
import com.example.shopping.domain.notification.listener.CustomerNotificationListener;
import com.example.shopping.domain.notification.service.MemberNotificationService;
import com.example.shopping.domain.order.repository.OrderRepository;
import com.example.shopping.domain.support.repository.InquiryRepository;

/** 취소·반품·교환 처리 결과 알림(완료·거절만 남기고 접수·처리 중은 남기지 않는다) */
class CustomerNotificationListenerTests {

	private final MemberNotificationService notifications = mock(MemberNotificationService.class);
	private final OrderClaimRepository claims = mock(OrderClaimRepository.class);
	private final CustomerNotificationListener listener = new CustomerNotificationListener(notifications,
			mock(OrderRepository.class), claims, mock(InquiryRepository.class));

	@Test
	void 반품_완료와_교환_거절을_남긴다() {
		OrderClaim returned = claim(ClaimType.RETURN);
		OrderClaim exchanged = claim(ClaimType.EXCHANGE);
		when(claims.findById(1L)).thenReturn(Optional.of(returned));
		when(claims.findById(2L)).thenReturn(Optional.of(exchanged));

		listener.onStatusChanged(new StatusChangedEvent(StatusHistoryTarget.CLAIM, 1L, "COMPLETED"));
		listener.onStatusChanged(new StatusChangedEvent(StatusHistoryTarget.CLAIM, 2L, "REJECTED"));

		verify(notifications).notify(5L, MemberNotificationType.CLAIM_COMPLETED, "반품이 완료되었습니다",
				"주문 A-100의 반품 신청을 처리했습니다.", "/mypage/claims/1");
		verify(notifications).notify(5L, MemberNotificationType.CLAIM_REJECTED, "교환 신청이 거절되었습니다",
				"주문 A-100의 교환 신청이 거절되었습니다. 신청 내역에서 사유를 확인하세요.", "/mypage/claims/2");
	}

	@Test
	void 접수_처리_중은_남기지_않고_알림이_실패해도_예외를_넘기지_않는다() {
		listener.onStatusChanged(new StatusChangedEvent(StatusHistoryTarget.CLAIM, 1L, "PROCESSING"));
		verify(claims, never()).findById(any());

		when(claims.findById(3L)).thenThrow(new IllegalStateException("db down"));
		listener.onStatusChanged(new StatusChangedEvent(StatusHistoryTarget.CLAIM, 3L, "COMPLETED"));
		verify(notifications, never()).notify(any(), any(), anyString(), anyString(), anyString());
	}

	private static OrderClaim claim(ClaimType type) {
		OrderClaim claim = mock(OrderClaim.class);
		when(claim.getMemberId()).thenReturn(5L);
		when(claim.getType()).thenReturn(type);
		when(claim.getOrderNo()).thenReturn("A-100");
		return claim;
	}
}
