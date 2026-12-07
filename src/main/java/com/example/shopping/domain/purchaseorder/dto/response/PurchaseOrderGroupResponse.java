package com.example.shopping.domain.purchaseorder.dto.response;

import java.time.OffsetDateTime;
import java.util.List;

import com.example.shopping.domain.purchaseorder.entity.PurchaseWindowState;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 발주처별 수집 묶음. 발주처 목록의 모든 발주처마다 하나씩 있고(수집 대상이 없으면 windowState empty),
 * 발주처를 알 수 없는 라인이 있으면 supplierId가 null인 '발주처 미지정' 묶음이 마지막에 붙는다.
 *
 * @param supplierId        발주처 ID. null이면 발주처 미지정 묶음(상품에 발주처가 없다)
 * @param supplierName      발주처 회사명. 미지정 묶음은 "발주처 미지정"
 * @param orderDeadlineDays 수집 마감 기한(일). 미지정 묶음은 null
 * @param autoOrderEnabled  마감 후 자동 발주 대상으로 표시하는지. 미지정 묶음은 false
 * @param windowStartedAt   수집 창 시작 = 수집 대상(waiting) 라인 중 가장 이른 주문 시각. 수집 대상이 없으면 null
 * @param windowClosesAt    수집 창 마감 = windowStartedAt + orderDeadlineDays × 24시간. 수집 대상이 없거나 미지정 묶음이면 null
 * @param windowState       수집 창 상태(waiting, closed, auto_target, empty). 마감 전 waiting, 마감 후 자동 발주 설정이면 auto_target
 *                          아니면 closed, 수집 대상이 없으면 empty
 * @param lines             이 발주처의 라인. 주문 시각(오래된 순)·주문번호·라인 번호 순
 */
public record PurchaseOrderGroupResponse(
		Long supplierId,
		String supplierName,
		Integer orderDeadlineDays,
		boolean autoOrderEnabled,
		OffsetDateTime windowStartedAt,
		OffsetDateTime windowClosesAt,
		@Schema(type = "string", allowableValues = { "waiting", "closed", "auto_target", "empty" })
		PurchaseWindowState windowState,
		List<PurchaseOrderLineResponse> lines) {
}
