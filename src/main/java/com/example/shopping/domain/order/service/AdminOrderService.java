package com.example.shopping.domain.order.service;

import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.util.StringUtils;

import com.example.shopping.domain.claim.entity.ClaimStatus;
import com.example.shopping.domain.claim.entity.ClaimType;
import com.example.shopping.domain.claim.repository.OrderClaimRepository;
import com.example.shopping.domain.history.entity.StatusHistoryTarget;
import com.example.shopping.domain.history.service.StatusHistoryService;
import com.example.shopping.domain.order.dto.response.AdminOrderDetailResponse;
import com.example.shopping.domain.order.dto.response.AdminOrderSummaryResponse;
import com.example.shopping.domain.order.dto.request.AdminOrderUpdateRequest;
import com.example.shopping.domain.order.entity.Order;
import com.example.shopping.domain.order.entity.OrderStatus;
import com.example.shopping.domain.order.repository.OrderRepository;
import com.example.shopping.domain.order.service.OrderCancelService;
import com.example.shopping.domain.payment.gateway.RefundAccount;
import com.example.shopping.domain.payment.repository.PaymentRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.persistence.LikePatterns;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.validation.SortValidator;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminOrderService {

	/**
	 * 허용 전이는 PAID→PREPARING(송장 불필요), PREPARING→SHIPPED(택배사·송장번호 필수), SHIPPED→DELIVERED(송장 불필요)뿐이다.
	 * 관리자가 직접 지정할 수 있는 상태는 배송 진행 단계뿐이다.
	 * 결제완료·취소·만료는 결제 승인, 환불, 재고 복구가 함께 일어나야 하므로 각 기능의 처리 흐름에서만 바뀐다.
	 */
	private static final Set<OrderStatus> FULFILLMENT_STATUSES = Set.of(
			OrderStatus.PREPARING, OrderStatus.SHIPPED, OrderStatus.DELIVERED);

	/**
	 * 관리자 상태 변경의 전이표(현재 상태 → 바꿀 수 있는 다음 상태). 한 단계씩만 앞으로 간다.
	 * OrderStatus의 전이표는 결제·취소 보정 같은 서버 내부 흐름(예: 취소 요청 → 상품 준비중 되돌림)도 담고 있어 이 API에 그대로 쓰지 않는다.
	 */
	private static final Map<OrderStatus, OrderStatus> ADMIN_NEXT_STATUS = Map.of(
			OrderStatus.PAID, OrderStatus.PREPARING,
			OrderStatus.PREPARING, OrderStatus.SHIPPED,
			OrderStatus.SHIPPED, OrderStatus.DELIVERED);

	private static final Set<String> SORTABLE = Set.of("id", "createdAt", "paidAt", "totalAmount");

	private final OrderRepository orderRepository;
	private final PaymentRepository paymentRepository;
	private final OrderCancelService orderCancelService;
	private final StatusHistoryService statusHistoryService;
	private final OrderClaimRepository orderClaimRepository;

	public PageResponse<AdminOrderSummaryResponse> search(OrderStatus status, Long memberId, String orderNo,
			Pageable pageable) {
		SortValidator.requireAllowed(pageable, SORTABLE);
		String orderNoPrefix = StringUtils.hasText(orderNo) ? LikePatterns.prefix(orderNo.trim()) : null;
		return PageResponse.from(orderRepository.search(status, memberId, orderNoPrefix, pageable)
				.map(AdminOrderSummaryResponse::from));
	}

	public AdminOrderDetailResponse getDetail(Long orderId) {
		return toDetail(find(orderId));
	}

	/** @param refundAccount 가상계좌로 입금까지 끝난 주문이면 필수(#241) */
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public void cancel(Long orderId, Long adminId, String reason, RefundAccount refundAccount) {
		orderCancelService.cancelByAdmin(orderId, adminId, reason.trim(), refundAccount);
	}

	@Transactional
	public AdminOrderDetailResponse update(Long orderId, AdminOrderUpdateRequest request) {
		Order order = find(orderId);

		if (request.status() != null) {
			if (!FULFILLMENT_STATUSES.contains(request.status())) {
				throw new BusinessException(ErrorCode.INVALID_ORDER_STATUS);
			}
			// 이미 그 상태면 그대로 둔다. 상태 전이표에 없는 변경은 409, 송장 없이 배송중은 400. 확인한 뒤에 바꾼다.
			if (order.getStatus() != request.status()) {
				if (order.getStatus() == OrderStatus.CANCEL_REQUESTED && request.status() == OrderStatus.SHIPPED) {
					// 취소를 처리하고 있는 주문은 보내지 않는다. 취소가 끝나거나 거절된 뒤에 다시 시도한다.
					throw new BusinessException(ErrorCode.ORDER_CANCEL_CLAIM_PENDING);
				}
				if (ADMIN_NEXT_STATUS.get(order.getStatus()) != request.status()) {
					throw new BusinessException(ErrorCode.INVALID_ORDER_STATUS);
				}
				requireInvoiceForShipping(order, request);
				if (request.status() == OrderStatus.SHIPPED && orderClaimRepository.existsByOrderIdAndTypeAndStatusIn(
						orderId, ClaimType.CANCEL, ClaimStatus.ACTIVE)) {
					// 고객이 취소를 신청한 주문을 그대로 보내지 않게 신청을 먼저 처리(완료·거절)하게 한다(#258).
					throw new BusinessException(ErrorCode.ORDER_CANCEL_CLAIM_PENDING);
				}
				order.changeStatus(request.status());
				statusHistoryService.record(StatusHistoryTarget.ORDER, orderId, request.status(), "관리자 상태 변경");
			}
		}

		if (request.courier() != null || request.trackingNumber() != null) {
			// 결제 전이거나 취소된 주문에는 송장을 등록할 수 없다.
			if (!FULFILLMENT_STATUSES.contains(order.getStatus())) {
				throw new BusinessException(ErrorCode.INVALID_ORDER_STATUS);
			}
			order.registerInvoice(trim(request.courier()), trim(request.trackingNumber()));
		}
		if (request.adminMemo() != null) {
			order.changeAdminMemo(request.adminMemo().trim());
		}
		return toDetail(order);
	}

	/** 배송중으로 바꾸려면 택배사·송장번호가 있어야 한다. 이 요청에 보낸 값도 센다. */
	private static void requireInvoiceForShipping(Order order, AdminOrderUpdateRequest request) {
		if (request.status() != OrderStatus.SHIPPED) {
			return;
		}
		String courier = request.courier() != null ? request.courier() : order.getCourier();
		String trackingNumber = request.trackingNumber() != null ? request.trackingNumber() : order.getTrackingNumber();
		if (!StringUtils.hasText(courier) || !StringUtils.hasText(trackingNumber)) {
			throw new BusinessException(ErrorCode.INVOICE_REQUIRED);
		}
	}

	private AdminOrderDetailResponse toDetail(Order order) {
		return AdminOrderDetailResponse.of(order,
				paymentRepository.findFirstByOrderIdOrderByIdDesc(order.getId()).orElse(null),
				statusHistoryService.list(StatusHistoryTarget.ORDER, order.getId()));
	}

	private Order find(Long orderId) {
		return orderRepository.findById(orderId)
				.orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
	}

	private String trim(String value) {
		return value == null ? null : value.trim();
	}
}
