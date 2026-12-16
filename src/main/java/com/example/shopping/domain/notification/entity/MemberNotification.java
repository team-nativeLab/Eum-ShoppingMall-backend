package com.example.shopping.domain.notification.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.example.shopping.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 알림함의 알림 한 건. 주문 발송·문의 답변처럼 회원에게 알릴 일이 생긴 트랜잭션에서 함께 저장한다.
 * 수신 설정과 관계없이 알림함에는 늘 남기고, 앱 푸시만 설정에 따라 보낸다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "member_notification", indexes = {
		@Index(name = "ix_member_notification_member", columnList = "member_id, id"),
		@Index(name = "ix_member_notification_created", columnList = "created_at") })
public class MemberNotification extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "member_id", nullable = false)
	private Long memberId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 30)
	private MemberNotificationType type;

	@Column(nullable = false, length = 100)
	private String title;

	@Column(nullable = false, length = 500)
	private String body;

	/** 누르면 이동할 화면 경로(예: /mypage/orders/{orderNo}). 없으면 null */
	@Column(name = "link_path", length = 255)
	private String linkPath;

	/** 읽은 시각. 읽지 않았으면 null */
	@Column(name = "read_at")
	private LocalDateTime readAt;

	public static MemberNotification of(Long memberId, MemberNotificationType type, String title, String body,
			String linkPath) {
		MemberNotification notification = new MemberNotification();
		notification.memberId = memberId;
		notification.type = type;
		notification.title = title;
		notification.body = body;
		notification.linkPath = linkPath;
		return notification;
	}

	public boolean isRead() {
		return readAt != null;
	}
}
