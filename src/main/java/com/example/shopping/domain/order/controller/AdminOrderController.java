package com.example.shopping.domain.order.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

import com.example.shopping.domain.order.dto.request.AdminOrderCancelRequest;
import com.example.shopping.domain.order.dto.response.AdminOrderDetailResponse;
import com.example.shopping.domain.order.dto.response.AdminOrderSummaryResponse;
import com.example.shopping.domain.order.dto.request.AdminOrderUpdateRequest;
import com.example.shopping.domain.order.entity.OrderStatus;
import com.example.shopping.domain.order.service.AdminOrderService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 관리자 주문 관리(조회, 배송 정보·상태 변경, 취소). ADMIN·SUPER_ADMIN만 호출할 수 있고 개인정보 조회·변경은 감사 로그에 남는다.
 * PATCH 상태 전이는 PAID→PREPARING→SHIPPED→DELIVERED이며 한 번에 한 단계만 이동한다. SHIPPED 전이는 택배사·송장번호가 필수다.
 * 전이표 밖의 변경은 409 INVALID_ORDER_STATUS, 송장 누락은 400 INVOICE_REQUIRED다. 취소 규칙은 각 메서드 설명에 적는다.
 */
@Tag(name = "주문 관리")
@RestController
@RequestMapping("/api/v1/admin/orders")
@RequiredArgsConstructor
public class AdminOrderController {

	private final AdminOrderService adminOrderService;

	/**
	 * ADM-010 전체 주문 목록·검색 (?status=&memberId=&orderNo=). 주문번호는 전체나 앞부분(예: 주문일 20261028)으로 찾는다.
	 *
	 * @param status   이 주문 상태의 주문만. 없으면 모두
	 * @param memberId 이 회원(회원 ID)의 주문만
	 * @param orderNo  주문번호 전체나 앞부분(예: 주문일 20261028)
	 */
	@GetMapping
	public ApiResponse<PageResponse<AdminOrderSummaryResponse>> orders(
			@RequestParam(required = false) OrderStatus status,
			@RequestParam(required = false) Long memberId,
			@RequestParam(required = false) String orderNo,
			@PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
		return ApiResponse.ok(adminOrderService.search(status, memberId, orderNo, pageable));
	}

	/**
	 * ADM-011 주문 상세 (품목·배송지·결제 정보)
	 *
	 * @param orderId 주문 ID(주문번호가 아니다)
	 */
	@GetMapping("/{orderId}")
	public ApiResponse<AdminOrderDetailResponse> order(@PathVariable Long orderId) {
		return ApiResponse.ok(adminOrderService.getDetail(orderId));
	}

	/**
	 * ADM-011 주문 상태 변경·송장 등록. 한 번에 한 단계씩 앞으로만 바꾼다. 성공한 상태·송장 변경은 결제·환불·재고·쿠폰·적립금에 영향을 주지 않는다.
	 * <p>
	 * 전이표(현재 상태→status)
	 * <ul>
	 * <li>허용: PAID→PREPARING(송장 불필요), PREPARING→SHIPPED(택배사·송장번호 필수, 없으면 400 INVOICE_REQUIRED),
	 * SHIPPED→DELIVERED(송장 불필요)</li>
	 * <li>그대로: 현재 상태와 같은 status를 보내면 아무것도 바꾸지 않고 200</li>
	 * <li>거절 409 ORDER_CANCEL_CLAIM_PENDING: CANCEL_REQUESTED→SHIPPED, 그리고 고객이 취소를 신청(처리 중)한 PREPARING→SHIPPED.
	 * 취소·신청을 먼저 완료하거나 거절한다.</li>
	 * <li>거절 409 INVALID_ORDER_STATUS: 그 밖의 모든 변경. 단계 건너뛰기(PAID→SHIPPED, PAID→DELIVERED, PREPARING→DELIVERED),
	 * 되돌리기(SHIPPED→PREPARING, DELIVERED→SHIPPED, DELIVERED→PREPARING), PENDING·PAYMENT_PROCESSING·WAITING_DEPOSIT·
	 * CANCEL_REQUESTED(SHIPPED 제외)·DELIVERED·CANCELED·EXPIRED에서의 변경, status로 PREPARING·SHIPPED·DELIVERED가 아닌 주문 상태
	 * (예: PAID, CANCELED)를 보낸 경우</li>
	 * <li>거절 400 INVALID_INPUT: status가 주문 상태 이름이 아닌 값</li>
	 * </ul>
	 * 결제·입금·만료·취소 상태는 서버가 바꾸고, 취소는 POST /api/v1/admin/orders/{orderId}/cancel이다.
	 *
	 * @param orderId 주문 ID(주문번호가 아니다)
	 */
	@PatchMapping("/{orderId}")
	@ApiErrorCodes({ ErrorCode.ORDER_NOT_FOUND, ErrorCode.INVALID_ORDER_STATUS, ErrorCode.INVOICE_REQUIRED,
			ErrorCode.ORDER_CANCEL_CLAIM_PENDING })
	public ApiResponse<AdminOrderDetailResponse> updateOrder(@PathVariable Long orderId,
			@Valid @RequestBody AdminOrderUpdateRequest request) {
		return ApiResponse.ok(adminOrderService.update(orderId, request));
	}

	/**
	 * ADMIN·SUPER_ADMIN은 PENDING·WAITING_DEPOSIT·PAID·PREPARING을 취소할 수 있다. 배송이 시작된 SHIPPED·DELIVERED는
	 * 409 CANCEL_NOT_ALLOWED_AFTER_SHIPPING이며 반품·교환 신청(POST /api/v1/orders/{orderNo}/claims, 관리자는 신청 관리)으로 처리한다.
	 * CANCEL_REQUESTED·CANCELED·EXPIRED는 409 CANCEL_NOT_ALLOWED다.
	 * 환불·쿠폰 복구·적립금 복구 규칙은 고객 취소(POST /api/v1/orders/{orderNo}/cancel)와 같은 처리를 쓴다.
	 * PENDING은 바로 EXPIRED로 끝내며 주문 생성 때 예약한 재고·쿠폰·사용 적립금을 복구한다. WAITING_DEPOSIT는 PG 취소 확인 뒤 EXPIRED로 끝내고,
	 * PG 응답이 불명확하면 CANCEL_REQUESTED로 유지해 보정 작업이 조회·재시도한다. PAID·PREPARING은 전액 환불 승인 뒤 CANCELED로 끝내며
	 * 재고·쿠폰·사용 적립금을 복구하고 판매 수량을 낮춘다. PG 결과가 불명확하면 202 CANCEL_PENDING_CONFIRMATION이며 보정 작업이 마무리한다.
	 * PG가 확실히 거절하면 주문은 원래 상태로 돌아가고 502 CANCEL_FAILED다. 취소 사유는 필수이며, 일부 취소는 이 경로에서 지원하지 않는다.
	 * 취소 불가 상태는 409 CANCEL_NOT_ALLOWED,
	 * 결제된 가상계좌 주문의 환불 계좌 누락은 400 REFUND_ACCOUNT_REQUIRED, 확인 중은 202 CANCEL_PENDING_CONFIRMATION이다.
	 *
	 * @param orderId 주문 ID(주문번호가 아니다)
	 */
	@PostMapping("/{orderId}/cancel")
	@ApiErrorCodes({ ErrorCode.ORDER_NOT_FOUND, ErrorCode.CANCEL_NOT_ALLOWED, ErrorCode.CANCEL_NOT_ALLOWED_AFTER_SHIPPING,
			ErrorCode.REFUND_ACCOUNT_REQUIRED, ErrorCode.CANCEL_FAILED, ErrorCode.CANCEL_PENDING_CONFIRMATION })
	public ApiResponse<AdminOrderDetailResponse> cancelOrder(@AuthenticationPrincipal Jwt jwt,
			@PathVariable Long orderId, @Valid @RequestBody AdminOrderCancelRequest request) {
		adminOrderService.cancel(orderId, CurrentMember.id(jwt), request.reason(),
				request.refundAccount() == null ? null : request.refundAccount().toRefundAccount());
		return ApiResponse.ok(adminOrderService.getDetail(orderId));
	}
}
