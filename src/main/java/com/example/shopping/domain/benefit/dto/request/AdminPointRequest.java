package com.example.shopping.domain.benefit.dto.request;

import java.time.LocalDateTime;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 관리자 적립금 지급·차감(#256). 회원 잔액에 바로 더하거나 뺀다. 잔액보다 많이 빼면 409(POINTS_INSUFFICIENT)
 *
 * @param memberId    회원 ID
 * @param amount      지급은 양수, 차감은 음수(원). 0은 안 된다
 * @param reason      조정 사유. 관리자 화면에만 보인다
 * @param description 회원의 적립금 내역에 보일 문구. 없으면 null(지급은 "관리자 지급", 차감은 "관리자 차감"으로 보인다)
 * @param expiresAt   지급한 적립금의 소멸 예정 시각(안내용). 없으면 null. 서버가 자동으로 소멸시키지는 않는다
 */
public record AdminPointRequest(
		@NotNull(message = "회원을 골라 주세요.")
		Long memberId,

		@NotNull(message = "금액을 입력해 주세요.")
		@Min(value = -1_000_000_000L, message = "한 번에 10억 원까지 조정할 수 있습니다.")
		@Max(value = 1_000_000_000L, message = "한 번에 10억 원까지 조정할 수 있습니다.")
		Long amount,

		@NotBlank(message = "조정 사유를 입력해 주세요.")
		@Size(max = 200, message = "조정 사유는 200자 이하로 입력해 주세요.")
		String reason,

		@Size(max = 100, message = "회원에게 보일 문구는 100자 이하로 입력해 주세요.")
		String description,

		LocalDateTime expiresAt) {
}
