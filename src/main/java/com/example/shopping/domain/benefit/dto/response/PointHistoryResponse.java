package com.example.shopping.domain.benefit.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.benefit.entity.PointHistory;

/**
 * 적립금 내역 한 줄(#256)
 *
 * @param id          내역 ID
 * @param description 내용(예: 주문 적립금 사용, 주문 취소 적립금 복원, 관리자 지급)
 * @param amount      적립은 양수, 사용·차감은 음수(원)
 * @param occurredAt  일어난 시각
 * @param expiresAt   적립한 적립금의 소멸 예정 시각(안내용). 없으면 null
 */
public record PointHistoryResponse(Long id, String description, long amount, LocalDateTime occurredAt,
		LocalDateTime expiresAt) {

	public static PointHistoryResponse from(PointHistory history) {
		return new PointHistoryResponse(history.getId(), history.getDescription(), history.getAmount(),
				history.getCreatedAt(), history.getExpiresAt());
	}
}
