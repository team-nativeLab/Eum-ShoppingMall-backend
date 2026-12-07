package com.example.shopping.domain.benefit.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.benefit.service.AdminPointIdempotencyService;

/**
 * 같은 Idempotency-Key로 처리한 적립금 지급·차감 결과(3-5). POST를 다시 보냈을 때 재생되는 결과와 같다.
 *
 * @param idempotencyKey 조회한 Idempotency-Key
 * @param result         처음 성공한 요청의 결과(적립금 내역 한 줄). 같은 키로 다시 보내도 이 결과만 돌려주고 다시 지급하지 않는다.
 * @param processedAt    처음 처리한 시각
 * @param expiresAt      보존이 끝나는 시각(처리 후 7일). 이 시각이 지나면 조회할 수 없고 같은 키가 새 요청으로 처리될 수 있다.
 */
public record AdminPointIdempotencyResponse(
		String idempotencyKey,
		AdminPointResponse result,
		LocalDateTime processedAt,
		LocalDateTime expiresAt) {

	public static AdminPointIdempotencyResponse from(AdminPointIdempotencyService.Stored stored) {
		return new AdminPointIdempotencyResponse(stored.idempotencyKey(), stored.response(), stored.processedAt(),
				stored.expiresAt());
	}
}
