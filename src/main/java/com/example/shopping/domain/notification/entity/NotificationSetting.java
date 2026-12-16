package com.example.shopping.domain.notification.entity;

import com.example.shopping.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 회원의 앱 푸시 수신 설정. 한 번도 바꾸지 않은 회원은 행이 없고 기본값(주문·배송, 취소·반품·교환, 문의 답변은 받음,
 * 광고성 푸시는 받지 않음)을 쓴다. 알림함에는 설정과 관계없이 늘 남긴다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "notification_setting")
public class NotificationSetting extends BaseTimeEntity {

	@Id
	@Column(name = "member_id")
	private Long memberId;

	@Column(name = "order_shipping", nullable = false)
	private boolean orderShipping = true;

	@Column(nullable = false)
	private boolean claim = true;

	@Column(name = "inquiry_answer", nullable = false)
	private boolean inquiryAnswer = true;

	/** 광고성 푸시. 마케팅 정보 수신 동의가 없으면 켜도 보내지 않는다. */
	@Column(name = "marketing_push", nullable = false)
	private boolean marketingPush;

	public static NotificationSetting defaults(Long memberId) {
		NotificationSetting setting = new NotificationSetting();
		setting.memberId = memberId;
		return setting;
	}

	public void change(boolean orderShipping, boolean claim, boolean inquiryAnswer, boolean marketingPush) {
		this.orderShipping = orderShipping;
		this.claim = claim;
		this.inquiryAnswer = inquiryAnswer;
		this.marketingPush = marketingPush;
	}

	/** 이 항목의 앱 푸시를 받는지(광고성 푸시는 마케팅 동의 여부를 따로 확인한다) */
	public boolean allows(NotificationCategory category) {
		return switch (category) {
			case ORDER_SHIPPING -> orderShipping;
			case CLAIM -> claim;
			case INQUIRY_ANSWER -> inquiryAnswer;
			case MARKETING -> marketingPush;
		};
	}
}
