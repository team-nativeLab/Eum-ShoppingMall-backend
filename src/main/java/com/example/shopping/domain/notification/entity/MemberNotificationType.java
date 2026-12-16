package com.example.shopping.domain.notification.entity;

/** 알림함 알림의 종류. 수신 설정(category)으로 앱 푸시를 끌 수 있다. */
public enum MemberNotificationType {
	/** 주문 상품 발송 */
	ORDER_SHIPPED(NotificationCategory.ORDER_SHIPPING),
	/** 배송 완료 */
	ORDER_DELIVERED(NotificationCategory.ORDER_SHIPPING),
	/** 취소·반품·교환 완료 */
	CLAIM_COMPLETED(NotificationCategory.CLAIM),
	/** 취소·반품·교환 거절 */
	CLAIM_REJECTED(NotificationCategory.CLAIM),
	/** 1:1 문의 답변 */
	INQUIRY_ANSWERED(NotificationCategory.INQUIRY_ANSWER);

	private final NotificationCategory category;

	MemberNotificationType(NotificationCategory category) {
		this.category = category;
	}

	public NotificationCategory category() {
		return category;
	}
}
