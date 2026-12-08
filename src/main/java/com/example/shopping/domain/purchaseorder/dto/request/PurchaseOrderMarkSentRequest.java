package com.example.shopping.domain.purchaseorder.dto.request;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 발주 전송 표시. 보낸 라인 키 중 수집 대상(waiting)인 라인만 보낸 것으로 기록한다.
 *
 * @param supplierId 이 발주처의 라인만 처리한다(웹 발주 관리 화면은 발주처 묶음 단위로 보낸다). 다른 발주처의 라인은 skipped다.
 *                   보내지 않으면 발주처가 있는 라인은 발주처와 상관없이 처리한다. 없는 발주처면 404(SUPPLIER_NOT_FOUND)
 * @param lineKeys   처리할 라인 키(500개까지). GET /api/v1/admin/purchase-orders의 lines[].orderId·lineIndex
 */
public record PurchaseOrderMarkSentRequest(
		@Positive(message = "발주처를 확인해 주세요.")
		Long supplierId,

		@NotEmpty(message = "발주를 보낼 라인을 골라 주세요.")
		@Size(max = 500, message = "한 번에 500개 라인까지 보낼 수 있습니다.")
		List<@NotNull(message = "라인을 확인해 주세요.") @Valid LineKey> lineKeys) {

	/**
	 * 발주 라인 키(주문 ID와 주문 안의 라인 번호)
	 *
	 * @param orderId   주문 ID
	 * @param lineIndex 주문 안의 라인 번호(0부터)
	 */
	@Schema(name = "PurchaseOrderLineKey")
	public record LineKey(
			@NotNull(message = "주문 ID를 입력해 주세요.")
			@Positive(message = "주문 ID를 확인해 주세요.")
			Long orderId,

			@NotNull(message = "라인 번호를 입력해 주세요.")
			@PositiveOrZero(message = "라인 번호는 0 이상이어야 합니다.")
			Integer lineIndex) {
	}
}
