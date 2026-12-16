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
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 앱 푸시를 받을 기기 하나. 기기(앱 설치)마다 한 줄이고, 같은 기기로 다른 계정에 로그인하면 그 계정으로 옮긴다.
 * 토큰은 기기를 가리키는 값이라 로그에 남기지 않는다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "push_token", uniqueConstraints = @UniqueConstraint(name = "uk_push_token_device", columnNames = "device_id"),
		indexes = @Index(name = "ix_push_token_member", columnList = "member_id"))
public class PushToken extends BaseTimeEntity {

	/** 회원 한 명이 등록할 수 있는 기기 수. 넘으면 가장 오래 갱신되지 않은 기기를 지운다. */
	public static final int MAX_PER_MEMBER = 10;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "member_id", nullable = false)
	private Long memberId;

	/** 앱이 설치될 때 만든 기기 식별자 */
	@Column(name = "device_id", nullable = false, length = 100)
	private String deviceId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 10)
	private PushPlatform platform;

	/** FCM 등록 토큰 */
	@Column(nullable = false, length = 500)
	private String token;

	/** 앱이 마지막으로 토큰을 등록한 시각. 앱은 켤 때마다 등록하고, 오래 등록하지 않은 기기는 지운다. */
	@Column(name = "last_registered_at", nullable = false)
	private LocalDateTime lastRegisteredAt;

	public static PushToken of(Long memberId, String deviceId, PushPlatform platform, String token,
			LocalDateTime now) {
		PushToken pushToken = new PushToken();
		pushToken.memberId = memberId;
		pushToken.deviceId = deviceId;
		pushToken.platform = platform;
		pushToken.token = token;
		pushToken.lastRegisteredAt = now;
		return pushToken;
	}

	/** 다시 등록한 기기. 토큰이 바뀌었거나 다른 계정으로 로그인했으면 그 값으로 바꾼다. */
	public void refresh(Long memberId, PushPlatform platform, String token, LocalDateTime now) {
		this.memberId = memberId;
		this.platform = platform;
		this.token = token;
		this.lastRegisteredAt = now;
	}

	@Override
	public String toString() {
		return "PushToken[id=" + id + ", memberId=" + memberId + ", platform=" + platform + ", token=****]";
	}
}
