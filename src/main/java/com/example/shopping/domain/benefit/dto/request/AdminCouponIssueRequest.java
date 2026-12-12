package com.example.shopping.domain.benefit.dto.request;

import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 관리자가 고른 회원에게 쿠폰 발급(#283)
 *
 * @param memberIds 받을 회원 ID(1,000명까지). 같은 ID는 한 번만 센다
 */
public record AdminCouponIssueRequest(
		@NotEmpty(message = "쿠폰을 받을 회원을 골라 주세요.")
		@Size(max = 1000, message = "한 번에 1,000명까지 발급할 수 있습니다.")
		List<@NotNull(message = "회원을 확인해 주세요.") @Positive(message = "회원을 확인해 주세요.") Long> memberIds) {
}
