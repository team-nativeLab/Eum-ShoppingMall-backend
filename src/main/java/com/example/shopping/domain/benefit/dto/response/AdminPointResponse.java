package com.example.shopping.domain.benefit.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.benefit.entity.PointHistory;

/**
 * 관리자 적립금 내역 한 줄(#256)
 *
 * @param id          내역 ID
 * @param memberId    회원 ID
 * @param amount      적립은 양수, 사용·차감은 음수(원)
 * @param description 회원에게 보이는 내용
 * @param reason      조정 사유(관리자에게만 보인다). 주문으로 생긴 내역은 description과 같다
 * @param orderId     주문으로 생긴 내역이면 주문 ID(관리자 주문 상세의 orderId). 아니면 null
 * @param adminId     관리자가 조정한 내역이면 그 관리자 ID. 아니면 null
 * @param occurredAt  일어난 시각
 * @param expiresAt   소멸 예정 시각(안내용). 없으면 null
 */
public record AdminPointResponse(Long id, Long memberId, long amount, String description, String reason,
		Long orderId, Long adminId, LocalDateTime occurredAt, LocalDateTime expiresAt) {

	public static AdminPointResponse from(PointHistory history) {
		return new AdminPointResponse(history.getId(), history.getMemberId(), history.getAmount(),
				history.getDescription(), history.getReason(), history.getOrderId(), history.getAdminId(),
				history.getCreatedAt(), history.getExpiresAt());
	}
}
