package com.example.shopping.domain.benefit.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 적립금 증감 내역(#256). 잔액은 member.point_balance에 함께 반영한다. 적립은 양수, 사용·차감은 음수다.
 * description은 회원에게 보이는 문구, reason은 관리자가 적은 사유(관리자 화면에만 보인다)다.
 */
@Entity
@Table(name = "point_history")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PointHistory {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long memberId;

	@Column(nullable = false)
	private long amount;

	@Column(nullable = false, length = 100)
	private String description;

	@Column(nullable = false, length = 200)
	private String reason;

	private Long orderId;

	private Long adminId;

	/** 적립한 적립금이 끝나는 시각(안내용). 자동 소멸은 아직 하지 않는다. */
	private LocalDateTime expiresAt;

	@Column(nullable = false)
	private LocalDateTime createdAt;

	public static PointHistory forOrder(Long memberId, long amount, String description, Long orderId,
			LocalDateTime now) {
		PointHistory history = new PointHistory();
		history.memberId = memberId;
		history.amount = amount;
		history.description = description;
		history.reason = description;
		history.orderId = orderId;
		history.createdAt = now;
		return history;
	}

	public static PointHistory byAdmin(Long memberId, long amount, String description, String reason, Long adminId,
			LocalDateTime expiresAt, LocalDateTime now) {
		PointHistory history = new PointHistory();
		history.memberId = memberId;
		history.amount = amount;
		history.description = description;
		history.reason = reason;
		history.adminId = adminId;
		history.expiresAt = expiresAt;
		history.createdAt = now;
		return history;
	}
}
