package com.example.shopping.domain.product.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 재고 조정(입고·차감). 최종 수량을 덮어쓰지 않고 지금 재고에 delta를 더한다(조정 중에 들어온 주문과 충돌하지 않는다).
 * 0은 400(INVALID_INPUT), 결과가 0보다 작아지면 409(OUT_OF_STOCK), 1,000,000,000을 넘으면 400(STOCK_LIMIT_EXCEEDED)이다.
 * 상품의 판매 상태(ON_SALE·SOLD_OUT·HIDDEN)는 바꾸지 않는다.
 *
 * @param delta  늘릴 수량(입고)은 양수, 줄일 수량(파손·분실·실사 차이)은 음수. -1,000,000~1,000,000이고 0은 안 된다.
 * @param reason 조정 사유 (예: 입고, 파손, 실사 차이). 관리자 변경 기록(감사 로그)에 남는다.
 */
public record StockAdjustmentRequest(
		@NotNull(message = "조정 수량을 입력해 주세요.")
		@Min(value = -1_000_000, message = "한 번에 100만 개까지 조정할 수 있습니다.")
		@Max(value = 1_000_000, message = "한 번에 100만 개까지 조정할 수 있습니다.")
		Integer delta,

		@Size(max = 200, message = "조정 사유는 200자 이하여야 합니다.")
		String reason) {
}
