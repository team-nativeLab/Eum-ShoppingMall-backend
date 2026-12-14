package com.example.shopping.domain.claim.service;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.claim.dto.request.AdminClaimCompleteRequest;
import com.example.shopping.domain.claim.dto.request.AdminClaimUpdateRequest;
import com.example.shopping.domain.claim.dto.response.AdminClaimResponse;
import com.example.shopping.domain.claim.dto.response.ClaimRefundPreviewResponse;
import com.example.shopping.domain.claim.entity.ClaimStatus;
import com.example.shopping.domain.claim.entity.ClaimType;
import com.example.shopping.domain.claim.entity.OrderClaim;
import com.example.shopping.domain.claim.repository.OrderClaimRepository;
import com.example.shopping.domain.order.entity.Order;
import com.example.shopping.domain.order.entity.OrderStatus;
import com.example.shopping.domain.order.repository.OrderRepository;
import com.example.shopping.domain.order.service.OrderCancelService;
import com.example.shopping.domain.order.service.RefundAccountStore;
import com.example.shopping.domain.payment.entity.Payment;
import com.example.shopping.domain.payment.entity.PaymentStatus;
import com.example.shopping.domain.payment.gateway.RefundAccount;
import com.example.shopping.domain.payment.repository.PaymentRepository;
import com.example.shopping.domain.upload.service.FileStorage;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.PageResponse;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 취소·반품·교환 신청 처리(#258). 완료는 유형마다 다르다.
 * <ul>
 * <li>취소: 관리자 주문 취소(OrderCancelService.cancelByAdmin)로 주문 전체를 취소한다. 취소가 끝나면 신청도 완료된다.</li>
 * <li>반품: 환불 금액을 계산해 PG에 부분 환불을 요청하고, 확인되면 재고·적립금·쿠폰을 반영해 완료한다.</li>
 * <li>교환: 보낼 옵션의 재고를 빼고(돌려받은 상품은 restock이면 되돌린다) 완료한다. 결제는 그대로 두고, 고객 사유면 고객이 낼
 * 교환 배송비를 남긴다.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class AdminClaimService {

	private static final String CANCEL_REASON_PREFIX = "고객 취소 신청: ";

	private final OrderClaimRepository orderClaimRepository;
	private final OrderRepository orderRepository;
	private final PaymentRepository paymentRepository;
	private final OrderCancelService orderCancelService;
	private final RefundAccountStore refundAccountStore;
	private final ClaimTxService claimTxService;
	private final ClaimRefundService claimRefundService;
	private final FileStorage fileStorage;

	/** 신청 목록. 조건을 보내지 않으면 그 조건은 보지 않는다. 최근 신청부터 */
	@Transactional(readOnly = true)
	public PageResponse<AdminClaimResponse> search(ClaimType type, ClaimStatus status, String orderNo, Long memberId,
			Pageable pageable) {
		String exactOrderNo = orderNo == null || orderNo.isBlank() ? null : orderNo.strip();
		return PageResponse.from(orderClaimRepository.search(type, status, exactOrderNo, memberId, pageable)
				.map(claim -> AdminClaimResponse.of(claim, null, fileStorage::temporaryUrl)));
	}

	public AdminClaimResponse detail(Long claimId) {
		return claimTxService.adminDetail(claimId);
	}

	public AdminClaimResponse update(Long claimId, AdminClaimUpdateRequest request) {
		claimTxService.update(claimId, request);
		return claimTxService.adminDetail(claimId);
	}

	/** 반품 환불 예정 금액(저장하지 않는다) */
	public ClaimRefundPreviewResponse refundPreview(Long claimId, boolean buyerPays) {
		return claimTxService.refundPreview(claimId, buyerPays);
	}

	/** 신청을 완료한다. 완료·거절된 신청이면 409(CLAIM_STATUS_CHANGE_NOT_ALLOWED), 환불을 처리하고 있으면 409(CLAIM_REFUND_IN_PROGRESS) */
	public AdminClaimResponse complete(Long claimId, Long adminId, AdminClaimCompleteRequest request) {
		OrderClaim claim = orderClaimRepository.findById(claimId)
				.orElseThrow(() -> new BusinessException(ErrorCode.CLAIM_NOT_FOUND));
		if (!claim.getStatus().isActive()) {
			throw new BusinessException(ErrorCode.CLAIM_STATUS_CHANGE_NOT_ALLOWED);
		}
		if (claim.getRefundStatus() != null) {
			throw new BusinessException(ErrorCode.CLAIM_REFUND_IN_PROGRESS);
		}
		switch (claim.getType()) {
			case CANCEL -> completeCancel(claim, adminId, request);
			case RETURN -> completeReturn(claim, request);
			case EXCHANGE -> claimTxService.completeExchange(claimId, request.buyerPays(), request.restockReturned());
		}
		return claimTxService.adminDetail(claimId);
	}

	/**
	 * 관리자 주문 취소로 주문 전체를 취소한다. 취소가 끝나면 주문 취소 처리(releaseHolds)가 신청을 완료로 바꾼다.
	 * PG 결과를 모르면 신청을 처리 중으로 두고 202(CANCEL_PENDING_CONFIRMATION)다. 취소 보정 작업이 끝내면 신청도 완료된다.
	 */
	private void completeCancel(OrderClaim claim, Long adminId, AdminClaimCompleteRequest request) {
		Order order = orderRepository.findById(claim.getOrderId())
				.orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
		OrderStatus status = order.getStatus();
		if (status == OrderStatus.CANCELED || status == OrderStatus.EXPIRED) {
			// 고객이 바로 취소했거나 결제 기한이 지나 주문이 먼저 끝났다.
			claimTxService.completeWithoutRefund(claim.getId(), "주문이 이미 취소·만료되어 완료");
			return;
		}
		if (status == OrderStatus.CANCEL_REQUESTED) {
			claimTxService.markProcessing(claim.getId(), "주문 취소 결과 확인 중");
			throw new BusinessException(ErrorCode.CANCEL_PENDING_CONFIRMATION);
		}
		RefundAccount account = request.refundAccount() != null ? request.refundAccount().toRefundAccount()
				: refundAccountStore.find(order.getId()).orElse(null);
		try {
			orderCancelService.cancelByAdmin(order.getId(), adminId, cancelReason(claim, request), account);
		} catch (BusinessException e) {
			if (e.getErrorCode() == ErrorCode.CANCEL_PENDING_CONFIRMATION) {
				claimTxService.markProcessing(claim.getId(), "주문 취소 결과 확인 중");
			}
			throw e;
		}
	}

	private static String cancelReason(OrderClaim claim, AdminClaimCompleteRequest request) {
		return request.reason() == null || request.reason().isBlank()
				? CANCEL_REASON_PREFIX + claim.getReason() : request.reason().strip();
	}

	/** 반품 환불. 관리자가 보낸 환불 계좌는 PG에 보내기 전에(트랜잭션 밖에서) 확인한다. */
	private void completeReturn(OrderClaim claim, AdminClaimCompleteRequest request) {
		RefundAccount override = null;
		if (request.refundAccount() != null) {
			Payment payment = paymentRepository.findFirstByOrderIdOrderByIdDesc(claim.getOrderId())
					.filter(p -> p.getStatus() == PaymentStatus.DONE)
					.orElseThrow(() -> new BusinessException(ErrorCode.CLAIM_NOT_ALLOWED));
			override = orderCancelService.checkRefundAccount(payment, request.refundAccount().toRefundAccount());
		}
		RefundPlan plan = claimTxService.startRefund(claim.getId(), request.buyerPays(), request.restockReturned(),
				override);
		claimRefundService.refund(plan);
	}
}
