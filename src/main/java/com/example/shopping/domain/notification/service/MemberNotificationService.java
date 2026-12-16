package com.example.shopping.domain.notification.service;

import java.time.LocalDateTime;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.notification.dto.response.MemberNotificationResponse;
import com.example.shopping.domain.notification.dto.response.UnreadCountResponse;
import com.example.shopping.domain.notification.entity.MemberNotification;
import com.example.shopping.domain.notification.entity.MemberNotificationType;
import com.example.shopping.domain.notification.push.PushMessage;
import com.example.shopping.domain.notification.repository.MemberNotificationRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.PageResponse;

import lombok.RequiredArgsConstructor;

/**
 * 알림함. 알릴 일이 생긴 트랜잭션에서 알림을 남기고, 수신 설정이 켜져 있으면 커밋된 뒤 앱 푸시도 보낸다.
 * 알림은 90일(NOTIFICATION_RETENTION_DAYS)이 지나면 지운다(PersonalDataRetentionCleaner).
 */
@Service
@RequiredArgsConstructor
public class MemberNotificationService {

	private final MemberNotificationRepository memberNotificationRepository;
	private final NotificationSettingService notificationSettingService;
	private final PushDispatcher pushDispatcher;

	/**
	 * 알림을 남긴다. 상태를 바꾸는 트랜잭션 안에서 부르며, 여기서 실패해도 그 트랜잭션을 롤백 전용으로 바꾸지 않도록
	 * 따로 트랜잭션을 걸지 않는다.
	 */
	public void notify(Long memberId, MemberNotificationType type, String title, String body, String linkPath) {
		memberNotificationRepository.save(MemberNotification.of(memberId, type, title, body, linkPath));
		if (notificationSettingService.allowsPush(memberId, type.category())) {
			pushDispatcher.dispatchAfterCommit(memberId, new PushMessage(type.name(), title, body, linkPath));
		}
	}

	/** 최근 알림부터 */
	@Transactional(readOnly = true)
	public PageResponse<MemberNotificationResponse> list(Long memberId, Pageable pageable) {
		return PageResponse.from(memberNotificationRepository
				.findByMemberIdOrderByIdDesc(memberId, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()))
				.map(MemberNotificationResponse::from));
	}

	@Transactional(readOnly = true)
	public UnreadCountResponse unreadCount(Long memberId) {
		return new UnreadCountResponse(memberNotificationRepository.countByMemberIdAndReadAtIsNull(memberId));
	}

	/** 읽음 처리. 이미 읽은 알림이어도 성공이고, 남의 알림이나 없는 알림은 404다. */
	@Transactional
	public void markRead(Long memberId, Long notificationId) {
		if (memberNotificationRepository.markRead(notificationId, memberId, LocalDateTime.now()) == 0
				&& !memberNotificationRepository.existsByIdAndMemberId(notificationId, memberId)) {
			throw new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND);
		}
	}

	@Transactional
	public void markAllRead(Long memberId) {
		memberNotificationRepository.markAllRead(memberId, LocalDateTime.now());
	}
}
