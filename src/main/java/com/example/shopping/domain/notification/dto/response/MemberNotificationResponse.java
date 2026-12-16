package com.example.shopping.domain.notification.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.notification.entity.MemberNotification;
import com.example.shopping.domain.notification.entity.MemberNotificationType;

/**
 * 알림함의 알림 한 건.
 *
 * @param id        알림 ID
 * @param type      ORDER_SHIPPED(발송), ORDER_DELIVERED(배송 완료), CLAIM_COMPLETED(취소·반품·교환 완료),
 *                  CLAIM_REJECTED(취소·반품·교환 거절), INQUIRY_ANSWERED(문의 답변)
 * @param title     제목
 * @param body      내용
 * @param linkPath  누르면 이동할 화면 경로(예: /mypage/orders/{orderNo}). 없으면 null
 * @param read      읽었는지
 * @param createdAt 알림 시각
 */
public record MemberNotificationResponse(Long id, MemberNotificationType type, String title, String body,
		String linkPath, boolean read, LocalDateTime createdAt) {

	public static MemberNotificationResponse from(MemberNotification notification) {
		return new MemberNotificationResponse(notification.getId(), notification.getType(), notification.getTitle(),
				notification.getBody(), notification.getLinkPath(), notification.isRead(), notification.getCreatedAt());
	}
}
