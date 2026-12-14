package com.example.shopping.domain.claim.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.claim.dto.request.ClaimCreateRequest;
import com.example.shopping.domain.claim.dto.request.ClaimReturnInvoiceRequest;
import com.example.shopping.domain.claim.dto.response.ClaimResponse;
import com.example.shopping.domain.claim.entity.ClaimStatus;
import com.example.shopping.domain.claim.entity.ClaimType;
import com.example.shopping.domain.claim.entity.OrderClaim;
import com.example.shopping.domain.claim.repository.OrderClaimRepository;
import com.example.shopping.domain.order.entity.Order;
import com.example.shopping.domain.order.entity.OrderStatus;
import com.example.shopping.domain.order.service.OrderCancelService;
import com.example.shopping.domain.order.service.OrderService;
import com.example.shopping.domain.payment.entity.PaymentStatus;
import com.example.shopping.domain.payment.gateway.RefundAccount;
import com.example.shopping.domain.payment.repository.PaymentRepository;
import com.example.shopping.domain.upload.service.FileStorage;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.PageResponse;

import lombok.RequiredArgsConstructor;

/** 고객 취소·반품·교환 신청(#258) */
@Service
@RequiredArgsConstructor
public class ClaimService {

	private final OrderService orderService;
	private final OrderClaimRepository orderClaimRepository;
	private final PaymentRepository paymentRepository;
	private final OrderCancelService orderCancelService;
	private final ClaimTxService claimTxService;
	private final FileStorage fileStorage;

	/**
	 * 신청을 접수한다. 환불 계좌는 은행을 부를 수 있어 트랜잭션 밖에서 먼저 확인하고, 그 전에 신청할 수 있는 주문인지 본다
	 * (신청할 수 없는 주문에 은행 확인을 쓰지 않게). 접수할 때 같은 확인을 잠금 안에서 다시 한다.
	 */
	public ClaimResponse submit(Long memberId, String orderNo, ClaimCreateRequest request) {
		Order order = orderService.findOwned(memberId, orderNo);
		ClaimTxService.checkClaimable(order, request.type());
		if (orderClaimRepository.existsByOrderIdAndStatusIn(order.getId(), ClaimStatus.ACTIVE)) {
			throw new BusinessException(ErrorCode.CLAIM_IN_PROGRESS);
		}
		return claimTxService.create(memberId, orderNo, request, refundAccount(order, request));
	}

	/**
	 * 결제 수단으로 돈을 돌려줄 신청(반품, 결제 뒤 취소)이면 환불 계좌를 확인한다. 입금까지 끝난 가상계좌만 계좌가 필요하고
	 * (없으면 400 REFUND_ACCOUNT_REQUIRED), 다른 결제 수단이면 보낸 계좌를 쓰지 않는다.
	 */
	private RefundAccount refundAccount(Order order, ClaimCreateRequest request) {
		boolean refunds = request.type() == ClaimType.RETURN || (request.type() == ClaimType.CANCEL
				&& OrderStatus.CUSTOMER_CANCELLABLE.contains(order.getStatus()));
		if (!refunds) {
			return null;
		}
		RefundAccount requested = request.refundAccount() == null ? null : request.refundAccount().toRefundAccount();
		return paymentRepository.findFirstByOrderIdOrderByIdDesc(order.getId())
				.filter(p -> p.getStatus() == PaymentStatus.DONE)
				.map(payment -> orderCancelService.checkRefundAccount(payment, requested))
				.orElse(null);
	}

	/** 접수 상태의 내 신청을 철회한다(ClaimTxService.withdraw). */
	public ClaimResponse withdraw(Long memberId, Long claimId) {
		return claimTxService.withdraw(memberId, claimId);
	}

	/** 직접 발송한 반품·교환 상품의 송장을 넣는다(ClaimTxService.registerReturnInvoice). */
	public ClaimResponse registerReturnInvoice(Long memberId, Long claimId, ClaimReturnInvoiceRequest request) {
		return claimTxService.registerReturnInvoice(memberId, claimId, request);
	}

	/** 내 신청 목록. 최근 신청부터 */
	@Transactional(readOnly = true)
	public PageResponse<ClaimResponse> myClaims(Long memberId, String orderNo, Pageable pageable) {
		// 최근 신청부터로 순서가 정해져 있어 정렬(sort)은 받지 않는다. 응답 필드 이름(requestedAt) 같은 값이 와도 400이 되지 않는다(#279).
		Pageable page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
		Page<OrderClaim> claims = orderNo == null || orderNo.isBlank()
				? orderClaimRepository.findByMemberIdOrderByIdDesc(memberId, page)
				: orderClaimRepository.findByMemberIdAndOrderNoOrderByIdDesc(memberId, orderNo.strip(), page);
		return PageResponse.from(claims.map(claim -> ClaimResponse.from(claim, fileStorage::temporaryUrl)));
	}
}
