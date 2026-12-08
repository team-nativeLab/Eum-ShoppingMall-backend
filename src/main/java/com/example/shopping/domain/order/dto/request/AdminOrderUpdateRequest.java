package com.example.shopping.domain.order.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.example.shopping.domain.order.entity.OrderStatus;
import com.example.shopping.global.validation.ValidationPatterns;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 관리자 주문 상태 변경·송장 등록. 보낸 항목만 처리한다(#248).
 * 상태는 PAID(결제완료) → PREPARING → SHIPPED → DELIVERED 순서로 한 단계씩만 바꾼다. 이미 그 상태면 그대로 두고,
 * 건너뛰거나(PAID → SHIPPED) 되돌리면 409(INVALID_ORDER_STATUS)이다. 취소 처리 중(CANCEL_REQUESTED)인 주문을 SHIPPED로 바꾸면
 * 409(ORDER_CANCEL_CLAIM_PENDING)이다. 결제·입금·만료·취소 상태는 서버가 바꾸고, 취소는
 * POST /api/v1/admin/orders/{orderId}/cancel이다. 송장만 고칠 때는 status 없이 courier·trackingNumber를 보낸다
 * (상품 준비중·배송중·배송완료 주문만, 아니면 409).
 *
 * @param status         바꿀 주문 상태. PREPARING(상품 준비중), SHIPPED(배송중), DELIVERED(배송완료) 중 하나.
 *                       SHIPPED로 바꿀 때 주문에 택배사·송장번호가 없으면 같은 요청에 courier와 trackingNumber를 모두 보내야 한다
 *                       (없으면 400 INVOICE_REQUIRED). 이미 등록한 송장이 있으면 status만 보내도 된다.
 * @param courier        택배사(50자 이하)
 * @param trackingNumber 송장번호(50자 이하)
 * @param adminMemo      고객에게 보이지 않는 내부 메모(#223). 빈 문자열이면 지운다.
 */
public record AdminOrderUpdateRequest(
		@Schema(allowableValues = { "PREPARING", "SHIPPED", "DELIVERED" })
		OrderStatus status,

		@Pattern(regexp = ValidationPatterns.HAS_TEXT, message = "택배사를 입력해 주세요.")
		@Size(max = 50, message = "택배사는 50자 이하여야 합니다.")
		String courier,

		@Pattern(regexp = ValidationPatterns.HAS_TEXT, message = "송장번호를 입력해 주세요.")
		@Size(max = 50, message = "송장번호는 50자 이하여야 합니다.")
		String trackingNumber,

		@Size(max = 2000, message = "메모는 2,000자 이하여야 합니다.")
		String adminMemo) {
}
