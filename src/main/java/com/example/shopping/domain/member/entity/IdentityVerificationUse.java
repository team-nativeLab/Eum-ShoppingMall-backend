package com.example.shopping.domain.member.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 한 번 쓴 본인인증(#239). 같은 본인인증 ID로 가입·계정 찾기·비밀번호 재설정을 여러 번 하지 못하게 남긴다.
 * 본인인증을 쓰는 작업과 같은 트랜잭션에서 남겨, 작업이 실패하면 다시 쓸 수 있다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IdentityVerificationUse {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, unique = true, length = 100)
	private String verificationId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 30)
	private IdentityVerificationPurpose purpose;

	@Column(nullable = false)
	private LocalDateTime usedAt;

	public static IdentityVerificationUse of(String verificationId, IdentityVerificationPurpose purpose,
			LocalDateTime usedAt) {
		IdentityVerificationUse use = new IdentityVerificationUse();
		use.verificationId = verificationId;
		use.purpose = purpose;
		use.usedAt = usedAt;
		return use;
	}
}
