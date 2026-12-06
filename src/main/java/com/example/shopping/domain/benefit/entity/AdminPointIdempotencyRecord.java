package com.example.shopping.domain.benefit.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** POST /api/v1/admin/points의 성공한 요청 재전송 기록. 원장 행과 같은 트랜잭션에서만 저장한다. */
@Entity
@Table(name = "admin_point_idempotency", uniqueConstraints = @UniqueConstraint(
		name = "uk_admin_point_idempotency_scope_key", columnNames = { "admin_id", "idempotency_key" }))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdminPointIdempotencyRecord {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "admin_id", nullable = false)
	private Long adminId;

	@Column(name = "idempotency_key", nullable = false, length = 128)
	private String idempotencyKey;

	@Column(name = "request_hash", nullable = false, length = 64)
	private String requestHash;

	@Column(name = "point_history_id", nullable = false)
	private Long pointHistoryId;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	public static AdminPointIdempotencyRecord create(Long adminId, String idempotencyKey, String requestHash,
			Long pointHistoryId, LocalDateTime createdAt) {
		AdminPointIdempotencyRecord record = new AdminPointIdempotencyRecord();
		record.adminId = adminId;
		record.idempotencyKey = idempotencyKey;
		record.requestHash = requestHash;
		record.pointHistoryId = pointHistoryId;
		record.createdAt = createdAt;
		return record;
	}
}
