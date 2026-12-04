package com.example.shopping.domain.benefit.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 쿠폰 코드 등록(#256)
 *
 * @param code 쿠폰 코드. 대소문자를 가리지 않는다
 */
public record CouponRedeemRequest(
		@NotBlank(message = "쿠폰 코드를 입력해 주세요.")
		@Size(max = 50, message = "쿠폰 코드를 확인해 주세요.")
		String code) {
}
