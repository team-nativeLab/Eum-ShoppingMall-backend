package com.example.shopping.domain.purchaseorder.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.purchaseorder.dto.request.PurchaseOrderMarkSentRequest;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderGroupResponse;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderMarkSentResponse;
import com.example.shopping.domain.purchaseorder.service.AdminPurchaseOrderService;
import com.example.shopping.domain.purchaseorder.service.PurchaseOrderFilter;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 관리자 발주 관리(1-1). ADMIN·SUPER_ADMIN만 부른다. 결제가 끝난 주문(paid·preparing·shipping·delivered)의 품목을 발주처별로 모아 보고,
 * 발주를 보낸 라인을 기록한다. 발주처는 지금 상품에 연결된 발주처이며, 서버가 발주처에 메일·팩스를 보내지는 않는다.
 */
@Tag(name = "발주 관리")
@RestController
@RequestMapping("/api/v1/admin/purchase-orders")
@RequiredArgsConstructor
public class AdminPurchaseOrderController {

	private final AdminPurchaseOrderService adminPurchaseOrderService;

	/**
	 * 발주처별 수집 묶음. 발주처 목록의 모든 발주처(최근 등록 순)를 주고, 수집 대상이 없는 발주처는 windowState empty다.
	 * 상품에 발주처가 없는 라인이 있으면 supplierId null인 '발주처 미지정' 묶음을 마지막에 붙인다.
	 * 결제 전·취소 처리 중·취소·만료 주문과 취소한 품목은 들어오지 않는다.
	 *
	 * <p>조회 조건(#313)은 모두 선택이고, 보낸 조건을 모두 만족하는 라인만 준다(AND). 조건을 보내지 않으면 전체를 준다.
	 * 단계·주문 상태·주문일·검색어 조건이 있으면 맞는 라인이 없는 발주처 묶음은 뺀다. supplierId만 보내면 라인이 없어도 그 발주처 묶음을 준다.
	 * 수집 창(windowStartedAt·windowClosesAt·windowState)은 조건과 상관없이 그 발주처의 모든 수집 대상으로 계산한 값이다.
	 * 값이 틀리면 400(INVALID_INPUT)
	 *
	 * @param supplierId    이 발주처의 묶음만. 없는 발주처면 빈 목록
	 * @param purchaseStage 이 발주 단계의 라인만(waiting, sent, shipping, delivered)
	 * @param orderStatus   이 주문 상태의 라인만(paid, preparing, shipping, delivered)
	 * @param orderedFrom   이 날짜부터 주문한 라인(YYYY-MM-DD, 한국 시간, 그날 포함)
	 * @param orderedTo     이 날짜까지 주문한 라인(YYYY-MM-DD, 한국 시간, 그날 포함)
	 * @param keyword       주문번호·상품명·옵션명 중 하나에 들어간 글자(대소문자 구분 없음)
	 */
	@GetMapping
	@ApiErrorCodes(ErrorCode.INVALID_INPUT)
	public ApiResponse<List<PurchaseOrderGroupResponse>> purchaseOrders(
			@RequestParam(required = false) Long supplierId,
			@Parameter(schema = @Schema(type = "string", allowableValues = { "waiting", "sent", "shipping", "delivered" }))
			@RequestParam(required = false) String purchaseStage,
			@Parameter(schema = @Schema(type = "string", allowableValues = { "paid", "preparing", "shipping", "delivered" }))
			@RequestParam(required = false) String orderStatus,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate orderedFrom,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate orderedTo,
			@RequestParam(required = false) String keyword) {
		return ApiResponse.ok(adminPurchaseOrderService.collection(PurchaseOrderFilter.of(supplierId, purchaseStage,
				orderStatus, orderedFrom, orderedTo, keyword)));
	}

	/**
	 * 발주 전송 표시. 보낸 라인 키 중 수집 대상(waiting: 결제완료·상품준비중이고 아직 보내지 않음)인 라인만 sentAt을 기록한다.
	 * 이미 보낸 라인(sentAt이 있음)은 다시 기록하지 않고 skipped(ALREADY_SENT)로 돌려주므로, 같은 요청을 다시 보내도 두 번 보내지 않는다.
	 * 다른 이유로 건너뛴 라인도 skippedLines에 이유와 함께 넣는다. 없는 발주처를 supplierId로 보내면 404(SUPPLIER_NOT_FOUND)
	 */
	@PostMapping("/mark-sent")
	@ApiErrorCodes({ ErrorCode.SUPPLIER_NOT_FOUND, ErrorCode.INVALID_INPUT })
	public ApiResponse<PurchaseOrderMarkSentResponse> markSent(
			@Valid @RequestBody PurchaseOrderMarkSentRequest request) {
		return ApiResponse.ok(adminPurchaseOrderService.markSent(request));
	}
}
