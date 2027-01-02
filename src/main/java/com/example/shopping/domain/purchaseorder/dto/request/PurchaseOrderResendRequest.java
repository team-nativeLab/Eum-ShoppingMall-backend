package com.example.shopping.domain.purchaseorder.dto.request;

import java.util.List;

import com.example.shopping.domain.purchaseorder.dto.request.PurchaseOrderMarkSentRequest.LineKey;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 발주 재전송(#314). 서버가 보내지 못한 라인(deliveryStatus가 failed 또는 unknown)을 발주서 한 장으로 다시 보낸다.
 *
 * @param supplierId           발주처 ID. 이 발주처의 라인만 보내고 다른 발주처의 라인은 건너뛴다. 없는 발주처면 404(SUPPLIER_NOT_FOUND)
 * @param lineKeys             다시 보낼 라인 키(500개까지). GET /api/v1/admin/purchase-orders의 lines[].orderId·lineIndex
 * @param confirmedNotReceived 발주처가 받지 못한 것을 확인했는지. 결과를 모르는 라인(unknown)은 이미 갔을 수 있어 true일 때만 다시 보낸다.
 *                             보내지 않으면 false
 */
public record PurchaseOrderResendRequest(
		@NotNull(message = "발주처를 골라 주세요.")
		@Positive(message = "발주처를 확인해 주세요.")
		Long supplierId,

		@NotEmpty(message = "다시 보낼 라인을 골라 주세요.")
		@Size(max = 500, message = "한 번에 500개 라인까지 보낼 수 있습니다.")
		List<@NotNull(message = "라인을 확인해 주세요.") @Valid LineKey> lineKeys,

		Boolean confirmedNotReceived) {
}
