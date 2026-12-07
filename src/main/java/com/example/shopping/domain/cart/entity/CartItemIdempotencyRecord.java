package com.example.shopping.domain.cart.entity;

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

/**
 * 장바구니 담기(POST /api/v1/cart/items)에 Idempotency-Key를 보낸 요청의 기록(3-6). 키는 선택이다.
 * 같은 회원이 같은 키·같은 본문을 다시 보내면 수량을 다시 더하지 않는다. 기록은 24시간 보관한다.
 */
@Entity
@Table(name = "cart_item_idempotency", uniqueConstraints = @UniqueConstraint(
		name = "uk_cart_item_idempotency_scope_key", columnNames = { "member_id", "idempotency_key" }))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CartItemIdempotencyRecord {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "member_id", nullable = false)
	private Long memberId;

	@Column(name = "idempotency_key", nullable = false, length = 128)
	private String idempotencyKey;

	// 옵션 ID와 수량의 SHA-256. 같은 키에 다른 본문이 오면 409다.
	@Column(name = "request_hash", nullable = false, length = 64)
	private String requestHash;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	public static CartItemIdempotencyRecord create(Long memberId, String idempotencyKey, String requestHash,
			LocalDateTime createdAt) {
		CartItemIdempotencyRecord record = new CartItemIdempotencyRecord();
		record.memberId = memberId;
		record.idempotencyKey = idempotencyKey;
		record.requestHash = requestHash;
		record.createdAt = createdAt;
		return record;
	}
}
