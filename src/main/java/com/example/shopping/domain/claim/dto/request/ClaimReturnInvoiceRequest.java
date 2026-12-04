package com.example.shopping.domain.claim.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 직접 발송(DIRECT)한 반품·교환 상품의 송장(#258)
 *
 * @param courier        택배사(50자 이하). 예: CJ대한통운
 * @param trackingNumber 송장번호(50자 이하)
 */
public record ClaimReturnInvoiceRequest(
		@NotBlank(message = "택배사를 입력해 주세요.")
		@Size(max = 50, message = "택배사는 50자 이하여야 합니다.")
		String courier,

		@NotBlank(message = "송장번호를 입력해 주세요.")
		@Size(max = 50, message = "송장번호는 50자 이하여야 합니다.")
		String trackingNumber) {
}
