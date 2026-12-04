package com.example.shopping.domain.claim.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.example.shopping.domain.order.service.OrderCancelService;
import com.example.shopping.domain.payment.gateway.PaymentGateway;
import com.example.shopping.domain.payment.gateway.PgPayment;
import com.example.shopping.domain.payment.gateway.PgRejectedException;
import com.example.shopping.domain.payment.gateway.PgUnavailableException;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.monitoring.ManualCheckAlerts;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 반품 환불의 PG 통신(#258). DB 트랜잭션 밖에서 부른다.
 * <p>
 * 환불은 PG 결제 잔액으로 확인한다: 같은 결제(주문번호·결제 키·결제 금액)이고 잔액이 요청 전 잔액 - 환불 금액이면 환불된 것이다.
 * PG 응답을 받지 못하면 신청은 환불 확인 중(refundStatus REQUESTED)으로 남고, 보정 작업(ClaimRefundScheduler)이 PG를 조회해
 * 마무리하거나 같은 멱등 키로 다시 보낸다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClaimRefundService {

	static final String REFUND_REASON = "반품 환불";
	private static final int IDEMPOTENCY_RETRY_CUTOFF_DAYS = 14;

	private final ClaimTxService claimTxService;
	private final PaymentGateway paymentGateway;
	private final ManualCheckAlerts alerts;

	/** 환불을 요청하고 결과를 반영한다. PG가 거절하면 환불 시작 전으로 되돌리고, 결과를 모르면 202(CLAIM_REFUND_PENDING_CONFIRMATION) */
	public void refund(RefundPlan plan) {
		if (plan.refundAmount() == 0) {
			claimTxService.finishRefund(plan.claimId(), null);
			return;
		}
		try {
			PgPayment result = send(plan);
			if (isRefunded(plan, result)) {
				claimTxService.finishRefund(plan.claimId(), result.balanceAmount());
				return;
			}
			log.error("신청 {} PG 환불 응답의 잔액이 예상과 다릅니다: status={}, balance={}, expected={}", plan.claimId(),
					result.status(), result.balanceAmount(), plan.balanceAfter());
			throw pending(plan);
		} catch (PgRejectedException e) {
			// 앞선 요청이 이미 처리됐을 수 있으니 조회해 본다.
			if (finishIfRefundedAtPg(plan)) {
				return;
			}
			claimTxService.revertRefund(plan.claimId());
			log.warn("신청 {} 반품 환불을 PG가 거절했습니다: {}", plan.claimId(), e.getMessage());
			throw new BusinessException(refundError(e.getCode()));
		} catch (PgUnavailableException e) {
			log.warn("신청 {} 반품 환불 결과를 확인하지 못했습니다. 보정 작업에서 다시 확인합니다: {}", plan.claimId(), e.getMessage());
			if (finishIfRefundedAtPg(plan)) {
				return;
			}
			throw pending(plan);
		}
	}

	/** 환불 확인 중에 멈춘 반품을 PG의 실제 잔액에 맞춘다. 조회 실패(PgUnavailableException)는 다음 주기에 다시 한다. */
	public void reconcile(Long claimId) {
		RefundPlan plan = claimTxService.pendingRefund(claimId);
		if (plan == null) {
			return;
		}
		Optional<PgPayment> actual = paymentGateway.findByOrderNo(plan.orderNo());
		if (actual.isPresent() && isRefunded(plan, actual.get())) {
			claimTxService.finishRefund(claimId, actual.get().balanceAmount());
			return;
		}
		if (actual.isEmpty() || !isUnrefunded(plan, actual.get())) {
			alerts.raise("claim_refund_mismatch", "반품 신청 {}(주문 {}) PG 결제 잔액이 환불 전·후 어느 쪽과도 맞지 않습니다.", claimId,
					plan.orderNo());
			return;
		}
		if (plan.requestedAt().isBefore(LocalDateTime.now().minusDays(IDEMPOTENCY_RETRY_CUTOFF_DAYS))) {
			alerts.raise("claim_refund_retry_expiring", "반품 신청 {}(주문 {}) 환불 요청이 멱등 키 15일 유효기간에 가까워 자동 재요청을 멈췄습니다.",
					claimId, plan.orderNo());
			return;
		}
		if (plan.accountRequired() && plan.refundAccount() == null) {
			alerts.raise("claim_refund_account_missing", "반품 신청 {}(주문 {}) 가상계좌 환불을 다시 요청할 환불 계좌가 없거나 풀 수 없습니다.",
					claimId, plan.orderNo());
			return;
		}
		// 처음 요청과 같은 키·금액으로 보낸다. 토스 멱등 키는 처음 요청 뒤 15일 동안 유효하다.
		try {
			PgPayment result = send(plan);
			if (isRefunded(plan, result)) {
				claimTxService.finishRefund(claimId, result.balanceAmount());
			} else {
				alerts.raise("claim_refund_incomplete", "반품 신청 {}(주문 {}) 환불 재요청 응답의 잔액이 예상과 다릅니다: balance={}, expected={}",
						claimId, plan.orderNo(), result.balanceAmount(), plan.balanceAfter());
			}
		} catch (PgRejectedException e) {
			if (finishIfRefundedAtPg(plan)) {
				return;
			}
			claimTxService.revertRefund(claimId);
			alerts.raise("claim_refund_rejected", "반품 신청 {}(주문 {}) 환불 재요청을 PG가 거절해 환불 전으로 되돌렸습니다. 관리자가 다시 완료해야 합니다: {}",
					claimId, plan.orderNo(), e.getCode());
		}
	}

	private PgPayment send(RefundPlan plan) {
		if (plan.refundsWholeBalance()) {
			return plan.refundAccount() == null
					? paymentGateway.cancel(plan.paymentKey(), REFUND_REASON, plan.idempotencyKey())
					: paymentGateway.cancel(plan.paymentKey(), REFUND_REASON, plan.idempotencyKey(), plan.refundAccount());
		}
		return paymentGateway.cancelPartial(plan.paymentKey(), REFUND_REASON, plan.idempotencyKey(),
				plan.refundAmount(), plan.refundAccount());
	}

	private boolean finishIfRefundedAtPg(RefundPlan plan) {
		try {
			Optional<PgPayment> actual = paymentGateway.findByOrderNo(plan.orderNo());
			if (actual.isPresent() && isRefunded(plan, actual.get())) {
				claimTxService.finishRefund(plan.claimId(), actual.get().balanceAmount());
				return true;
			}
			return false;
		} catch (PgUnavailableException e) {
			log.warn("신청 {} 환불 상태를 조회하지 못했습니다: {}", plan.claimId(), e.getMessage());
			return false;
		}
	}

	private static boolean isRefunded(RefundPlan plan, PgPayment pg) {
		return isSamePayment(plan, pg) && pg.balanceAmount() == plan.balanceAfter();
	}

	private static boolean isUnrefunded(RefundPlan plan, PgPayment pg) {
		return isSamePayment(plan, pg) && pg.balanceAmount() == plan.balanceBefore();
	}

	private static boolean isSamePayment(RefundPlan plan, PgPayment pg) {
		return plan.orderNo().equals(pg.orderNo()) && plan.paymentKey().equals(pg.paymentKey())
				&& pg.totalAmount() == plan.orderTotal();
	}

	/** 환불 계좌 때문에 거절했으면 고칠 수 있게 알려 준다. 나머지는 환불 실패다. */
	private static ErrorCode refundError(String pgCode) {
		ErrorCode error = OrderCancelService.refundAccountError(pgCode);
		return error == ErrorCode.CANCEL_FAILED ? ErrorCode.CLAIM_REFUND_FAILED : error;
	}

	private BusinessException pending(RefundPlan plan) {
		log.error("신청 {}(주문 {}) 반품 환불 결과 미확정. 보정 작업이 마무리합니다.", plan.claimId(), plan.orderNo());
		return new BusinessException(ErrorCode.CLAIM_REFUND_PENDING_CONFIRMATION);
	}
}
