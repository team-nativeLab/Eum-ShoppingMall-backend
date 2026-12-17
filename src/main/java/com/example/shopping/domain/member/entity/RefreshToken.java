package com.example.shopping.domain.member.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.ColumnDefault;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Refresh 토큰. DB가 유출돼도 토큰을 쓸 수 없도록 원문이 아니라 서버 키로 만든 해시(HMAC-SHA256)만 저장한다. */
@Entity
@Table(indexes = { @Index(columnList = "member_id"), @Index(name = "ix_refresh_token_family", columnList = "family_id") })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshToken {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "member_id", nullable = false)
	private Long memberId;

	@Column(nullable = false, unique = true, length = 64)
	private String tokenHash;

	@Column(nullable = false)
	private LocalDateTime expiresAt;

	@ColumnDefault("0")
	@Column(name = "token_version", nullable = false)
	private long tokenVersion;

	// 재발급에 사용된 시각. 한 번 쓴 토큰은 다시 쓸 수 없다. 아직 쓰지 않았으면 null
	private LocalDateTime usedAt;

	// 토큰 계열(로그인 세션) ID. 로그인할 때 새로 만들고 재발급한 토큰에 그대로 넘긴다. 로그아웃하면 이 계열을 모두 지운다.
	@Column(name = "family_id", nullable = false, length = 36)
	private String familyId;

	// 관리자 세션이 끝나는 시각(#164). 재발급해도 이 시각을 넘지 못하고 새 토큰에 그대로 넘어간다. 회원 세션은 null
	private LocalDateTime sessionExpiresAt;

	public static RefreshToken create(Long memberId, String tokenHash, LocalDateTime expiresAt, long tokenVersion,
			String familyId) {
		return create(memberId, tokenHash, expiresAt, tokenVersion, null, familyId);
	}

	public static RefreshToken create(Long memberId, String tokenHash, LocalDateTime expiresAt, long tokenVersion,
			LocalDateTime sessionExpiresAt, String familyId) {
		RefreshToken token = new RefreshToken();
		token.memberId = memberId;
		token.tokenHash = tokenHash;
		token.expiresAt = expiresAt;
		token.tokenVersion = tokenVersion;
		token.sessionExpiresAt = sessionExpiresAt;
		token.familyId = familyId;
		return token;
	}
}
