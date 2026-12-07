package com.example.shopping.domain.order.service;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.example.shopping.domain.order.dto.response.OrderDetailResponse;
import com.example.shopping.domain.order.entity.Order;
import com.example.shopping.domain.order.entity.OrderStatus;
import com.example.shopping.domain.order.repository.OrderRepository;
import com.example.shopping.domain.payment.entity.Payment;
import com.example.shopping.domain.payment.entity.PaymentStatus;
import com.example.shopping.domain.payment.gateway.BankAccountVerifier;
import com.example.shopping.domain.payment.gateway.PaymentGateway;
import com.example.shopping.domain.payment.gateway.PgPayment;
import com.example.shopping.domain.payment.gateway.PgPayment.PgStatus;
import com.example.shopping.domain.payment.gateway.PgRejectedException;
import com.example.shopping.domain.payment.gateway.PgUnavailableException;
import com.example.shopping.domain.payment.gateway.RefundAccount;
import com.example.shopping.domain.payment.repository.PaymentRepository;
import com.example.shopping.domain.payment.service.PgPaymentMatcher;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.monitoring.ManualCheckAlerts;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 고객 주문 취소와 취소 결과 보정. PG 통신은 DB 트랜잭션 밖에서 수행한다. */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderCancelService {

	/** 결제된 주문을 PG 취소로 취소할 수 있는 상태. 고객·관리자가 같다. */
	private static final Set<OrderStatus> CANCELABLE = OrderStatus.CUSTOMER_CANCELLABLE;
	private static final String CUSTOMER_CANCEL_REASON = "고객 주문 취소";
	private static final int IDEMPOTENCY_RETRY_CUTOFF_DAYS = 14;

	private final OrderService orderService;
	private final OrderRepository orderRepository;
	private final OrderTxService orderTxService;
	private final PaymentRepository paymentRepository;
	private final PaymentGateway paymentGateway;
	private final ManualCheckAlerts alerts;
	private final BankAccountVerifier bankAccountVerifier;
	private final RefundAccountStore refundAccountStore;

	/** @param refundAccount 가상계좌로 입금까지 끝난 주문이면 필수(#241). 다른 결제 수단이면 쓰지 않는다. */
	public OrderDetailResponse cancel(Long memberId, String orderNo, RefundAccount refundAccount) {
		Order order = orderService.findOwned(memberId, orderNo);
		Payment payment = paymentRepository.findFirstByOrderIdOrderByIdDesc(order.getId())
				.filter(p -> p.getStatus() == PaymentStatus.DONE)
				.orElse(null);
		cancelPaidOrder(order, payment, CUSTOMER_CANCEL_REASON, memberId, refundAccount);
		return orderService.getMyOrder(memberId, orderNo);
	}

	/**
	 * 환불 계좌 확인(#241). 남의 계좌 예금주를 알아보는 데 쓰지 못하게, 환불 계좌가 필요한 본인 주문(가상계좌로 입금까지 끝났고
	 * 아직 취소할 수 있는 주문)에만 확인한다.
	 */
	public boolean verifyRefundAccount(Long memberId, String orderNo, RefundAccount refundAccount) {
		if (!bankAccountVerifier.enabled()) {
			throw new BusinessException(ErrorCode.BANK_ACCOUNT_VERIFICATION_NOT_CONFIGURED);
		}
		Order order = orderService.findOwned(memberId, orderNo);
		boolean required = CANCELABLE.contains(order.getStatus())
				&& paymentRepository.findFirstByOrderIdOrderByIdDesc(order.getId())
						.filter(p -> p.isVirtualAccount() && p.getStatus() == PaymentStatus.DONE)
						.isPresent();
		if (!required) {
			throw new BusinessException(ErrorCode.REFUND_ACCOUNT_NOT_REQUIRED);
		}
		return bankAccountVerifier.matches(refundAccount);
	}

	/**
	 * 관리자 주문 취소. 결제 전 주문은 바로 만료하고, 가상계좌 대기 주문은 PG 취소 확인 뒤 만료한다.
	 * 결제가 끝난 주문(PAID·PREPARING)은 고객 취소와 같은 cancelPaidOrder로 환불·쿠폰·적립금·재고를 되돌린다.
	 * 배송이 시작된 주문(SHIPPED·DELIVERED)은 취소 대신 반품·교환 신청으로 처리하게 409(CANCEL_NOT_ALLOWED_AFTER_SHIPPING)로 알린다.
	 */
	public void cancelByAdmin(Long orderId, Long adminId, String reason, RefundAccount refundAccount) {
		Order order = orderRepository.findById(orderId)
				.orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
		OrderStatus previous = order.getStatus();
		if (previous == OrderStatus.SHIPPED || previous == OrderStatus.DELIVERED) {
			throw new BusinessException(ErrorCode.CANCEL_NOT_ALLOWED_AFTER_SHIPPING);
		}
		String cancelKey = newCancelIdempotencyKey();
		if (previous == OrderStatus.PENDING) {
			if (!orderTxService.claimCancel(orderId, previous, cancelKey, reason, adminId)) {
				throw new BusinessException(ErrorCode.CANCEL_NOT_ALLOWED);
			}
			orderTxService.completeUnpaidAdminCancellation(orderId, null);
			return;
		}
		if (previous == OrderStatus.WAITING_DEPOSIT) {
			Payment payment = paymentRepository.findFirstByOrderIdOrderByIdDesc(orderId)
					.filter(p -> p.getStatus() == PaymentStatus.WAITING_DEPOSIT)
					.orElseThrow(() -> new BusinessException(ErrorCode.CANCEL_NOT_ALLOWED));
			if (!orderTxService.claimCancel(orderId, previous, cancelKey, reason, adminId)) {
				throw new BusinessException(ErrorCode.CANCEL_NOT_ALLOWED);
			}
			try {
				PgPayment result = paymentGateway.cancel(payment.getPaymentKey(), reason, cancelKey);
				if (isFullyCanceled(order, payment, result)) {
					orderTxService.completeUnpaidAdminCancellation(orderId, payment.getId());
					return;
				}
				throw pendingCancellation(order.getOrderNo());
			} catch (PgRejectedException e) {
				if (isCanceledAtPg(order, payment)) {
					orderTxService.completeUnpaidAdminCancellation(orderId, payment.getId());
					return;
				}
				orderTxService.revertCancel(orderId, previous);
				throw new BusinessException(ErrorCode.CANCEL_FAILED);
			} catch (PgUnavailableException e) {
				if (isCanceledAtPg(order, payment)) {
					orderTxService.completeUnpaidAdminCancellation(orderId, payment.getId());
					return;
				}
				throw pendingCancellation(order.getOrderNo());
			}
		}
		if (!CANCELABLE.contains(previous)) {
			throw new BusinessException(ErrorCode.CANCEL_NOT_ALLOWED);
		}
		Payment payment = paymentRepository.findFirstByOrderIdOrderByIdDesc(orderId)
				.filter(p -> p.getStatus() == PaymentStatus.DONE)
				.orElse(null);
		cancelPaidOrder(order, payment, reason, adminId, refundAccount);
	}

	private void cancelPaidOrder(Order order, Payment payment, String reason, Long actorId,
			RefundAccount refundAccount) {
		OrderStatus previous = order.getStatus();
		String cancelKey = newCancelIdempotencyKey();
		if (!CANCELABLE.contains(previous) || payment == null) {
			throw new BusinessException(ErrorCode.CANCEL_NOT_ALLOWED);
		}
		// 가상계좌 환불 계좌(#241)는 취소를 시작하기 전에 확인한다. PG·은행 호출이므로 DB 트랜잭션 밖이다.
		RefundAccount account = refundAccountFor(payment, refundAccount);
		if (!orderTxService.claimCancel(order.getId(), previous, cancelKey, reason, actorId)) {
			throw new BusinessException(ErrorCode.CANCEL_NOT_ALLOWED);
		}
		if (account != null) {
			// 결과를 알 수 없어 보정 작업이 같은 요청을 다시 보낼 때 쓴다. 취소가 끝나거나 되돌려지면 지운다.
			// 저장하지 못하면 PG에 보내기 전이므로 취소를 되돌린다.
			try {
				refundAccountStore.save(order.getId(), account);
			} catch (RuntimeException e) {
				orderTxService.revertCancel(order.getId(), previous);
				throw e;
			}
		}
		try {
			PgPayment result = cancelAtPg(payment, reason, cancelKey, account);
			if (isFullyCanceled(order, payment, result)) {
				completeCancel(order, payment);
				return;
			}
			log.error("주문 {} PG 취소 응답이 전액 취소 상태가 아닙니다: status={}, balance={}",
					order.getOrderNo(), result.status(), result.balanceAmount());
			throw pendingCancellation(order.getOrderNo());
		} catch (PgRejectedException e) {
			// Toss의 명확한 4xx 거절은 취소 미처리를 뜻한다. 조회가 가능하면 이전 요청의 취소 여부도 우선 대조한다.
			if (isCanceledAtPg(order, payment)) {
				completeCancel(order, payment);
				return;
			}
			orderTxService.revertCancel(order.getId(), previous);
			refundAccountStore.delete(order.getId());
			log.warn("주문 {} 환불 요청이 PG에서 거절되었습니다: {}", order.getOrderNo(), e.getMessage());
			throw new BusinessException(refundAccountError(e.getCode()));
		} catch (PgUnavailableException e) {
			log.warn("주문 {} 환불 결과를 확인하지 못했습니다. 취소 보정 작업에서 재시도합니다: {}",
					order.getOrderNo(), e.getMessage());
			if (isCanceledAtPg(order, payment)) {
				completeCancel(order, payment);
				return;
			}
			throw pendingCancellation(order.getOrderNo());
		}
	}

	/**
	 * 환불에 쓸 계좌를 확인한다(반품·취소 신청, #258). 가상계좌 결제가 아니면 계좌가 필요 없어 null이다.
	 * 가상계좌인데 계좌가 없으면 400(REFUND_ACCOUNT_REQUIRED), 계좌인증을 켰고 예금주가 다르면 400이다.
	 * 은행을 부를 수 있으므로 DB 트랜잭션 밖에서 부른다.
	 */
	public RefundAccount checkRefundAccount(Payment payment, RefundAccount refundAccount) {
		return refundAccountFor(payment, refundAccount);
	}

	/**
	 * 입금까지 끝난 가상계좌 결제는 환불 계좌가 있어야 취소된다(#241). 계좌인증을 켰으면 예금주를 먼저 확인하고,
	 * 다른 결제 수단이면 보낸 계좌를 쓰지 않는다. 계좌인증은 화면 안내용 사전 확인이다. 토스가 결제 취소에서 계좌를 다시
	 * 확인하므로, 은행 점검 시간처럼 계좌인증을 쓸 수 없으면 확인을 건너뛰고 취소를 요청한다.
	 */
	private RefundAccount refundAccountFor(Payment payment, RefundAccount refundAccount) {
		if (!payment.isVirtualAccount()) {
			return null;
		}
		if (refundAccount == null) {
			throw new BusinessException(ErrorCode.REFUND_ACCOUNT_REQUIRED);
		}
		if (bankAccountVerifier.enabled() && !holderMatches(refundAccount)) {
			throw new BusinessException(ErrorCode.REFUND_ACCOUNT_HOLDER_MISMATCH);
		}
		return refundAccount;
	}

	private boolean holderMatches(RefundAccount refundAccount) {
		try {
			return bankAccountVerifier.matches(refundAccount);
		} catch (BusinessException e) {
			if (e.getErrorCode() != ErrorCode.BANK_ACCOUNT_VERIFICATION_UNAVAILABLE) {
				throw e;
			}
			log.warn("계좌인증을 쓸 수 없어 예금주를 미리 확인하지 않고 환불을 요청합니다. 토스가 취소할 때 계좌를 확인합니다.");
			return true;
		}
	}

	private PgPayment cancelAtPg(Payment payment, String reason, String idempotencyKey, RefundAccount account) {
		return account == null ? paymentGateway.cancel(payment.getPaymentKey(), reason, idempotencyKey)
				: paymentGateway.cancel(payment.getPaymentKey(), reason, idempotencyKey, account);
	}

	private void completeCancel(Order order, Payment payment) {
		orderTxService.completeCancel(order.getId(), payment.getId());
		refundAccountStore.delete(order.getId());
	}

	/** 토스가 환불 계좌 때문에 거절했으면 고객이 고칠 수 있게 알려 준다(#241). 나머지는 취소 실패다. */
	public static ErrorCode refundAccountError(String pgCode) {
		if ("INVALID_REFUND_ACCOUNT_INFO".equals(pgCode)) {
			return ErrorCode.REFUND_ACCOUNT_HOLDER_MISMATCH;
		}
		if ("INVALID_REFUND_ACCOUNT_NUMBER".equals(pgCode) || "INVALID_BANK".equals(pgCode)
				|| "FORBIDDEN_BANK_REFUND_REQUEST".equals(pgCode) || "FAILED_CLOSED_ACCOUNT_REFUND".equals(pgCode)) {
			return ErrorCode.REFUND_ACCOUNT_INVALID;
		}
		return ErrorCode.CANCEL_FAILED;
	}

	/** 취소 중 멈춘 주문과 과거 CANCELED/DONE 불일치 주문을 보정한다. */
	public void reconcileCancellation(Long orderId) {
		LocalDateTime now = LocalDateTime.now();
		if (!orderTxService.claimCancellationRecovery(orderId, now)) {
			return;
		}
		Order order = orderRepository.findById(orderId).orElse(null);
		if (order == null) {
			return;
		}
		Payment payment = paymentRepository.findFirstByOrderIdOrderByIdDesc(orderId).orElse(null);
		if (payment == null || (payment.getStatus() != PaymentStatus.DONE
				&& payment.getStatus() != PaymentStatus.WAITING_DEPOSIT)) {
			if (order.getStatus() == OrderStatus.CANCEL_REQUESTED) {
				alerts.raise("cancel_payment_missing", "주문 {} 취소 보정에 필요한 완료 결제 기록이 없습니다.", order.getOrderNo());
			}
			return;
		}

		Optional<PgPayment> actual;
		try {
			actual = paymentGateway.findByOrderNo(order.getOrderNo());
		} catch (PgUnavailableException e) {
			log.warn("주문 {} PG 취소 상태 조회 실패. 다음 주기에 재시도합니다: {}", order.getOrderNo(), e.getMessage());
			return;
		}

		if (actual.isPresent() && isFullyCanceled(order, payment, actual.get())) {
			completeConfirmedCancellation(order, payment);
			return;
		}
		if (actual.isEmpty() || !isUncanceledPayment(order, actual.get(), payment)) {
			alerts.raise("cancel_pg_mismatch", "주문 {} PG 상태가 취소 보정 조건과 맞지 않습니다.", order.getOrderNo());
			return;
		}
		LocalDateTime cancelRequestedAt = order.getCancelRequestedAt() == null
				? order.getUpdatedAt() : order.getCancelRequestedAt();
		if (cancelRequestedAt.isBefore(now.minusDays(IDEMPOTENCY_RETRY_CUTOFF_DAYS))) {
			alerts.raise("cancel_retry_expiring", "주문 {} 취소 요청이 멱등 키 15일 유효기간에 가까워 자동 재요청을 멈췄습니다.",
					order.getOrderNo());
			return;
		}

		// 입금까지 끝난 가상계좌는 처음 요청의 환불 계좌로 다시 보낸다(#241). 없으면 사람이 확인한다.
		RefundAccount account = null;
		if (payment.isVirtualAccount() && payment.getStatus() == PaymentStatus.DONE) {
			account = refundAccountStore.find(orderId).orElse(null);
			if (account == null) {
				alerts.raise("cancel_refund_account_missing", "주문 {} 가상계좌 환불을 다시 요청할 환불 계좌가 없거나 풀 수 없습니다.",
						order.getOrderNo());
				return;
			}
		}
		// 처음 요청과 같은 키를 사용한다. Toss 멱등 키는 최초 요청 후 15일 동안 유효하다.
		try {
			PgPayment result = cancelAtPg(payment, cancellationReason(order), recoveryIdempotencyKey(order), account);
			if (isFullyCanceled(order, payment, result)) {
				completeConfirmedCancellation(order, payment);
			} else {
				alerts.raise("cancel_incomplete", "주문 {} 재취소 응답이 전액 취소 상태가 아닙니다: status={}, balance={}",
						order.getOrderNo(), result.status(), result.balanceAmount());
			}
		} catch (PgRejectedException e) {
			if (isCanceledAtPg(order, payment)) {
				completeConfirmedCancellation(order, payment);
				return;
			}
			if (order.getStatus() == OrderStatus.CANCEL_REQUESTED && order.getCancelPreviousStatus() != null) {
				orderTxService.revertCancel(orderId, order.getCancelPreviousStatus());
				refundAccountStore.delete(orderId);
				log.warn("주문 {} PG가 취소를 확실히 거절해 이전 주문 상태로 복구했습니다: {}",
						order.getOrderNo(), e.getMessage());
			} else {
				alerts.raise("cancel_rejected", "과거 주문 {} PG가 취소 재요청을 거절했습니다: {}",
						order.getOrderNo(), e.getMessage());
			}
		} catch (PgUnavailableException e) {
			log.warn("주문 {} 재취소 결과를 확인하지 못했습니다. 다음 주기에 재시도합니다: {}",
					order.getOrderNo(), e.getMessage());
		}
	}

	private void completeConfirmedCancellation(Order order, Payment payment) {
		if (payment.getStatus() == PaymentStatus.WAITING_DEPOSIT) {
			orderTxService.completeUnpaidAdminCancellation(order.getId(), payment.getId());
		} else {
			completeCancel(order, payment);
		}
	}

	private boolean isCanceledAtPg(Order order, Payment payment) {
		try {
			return paymentGateway.findByOrderNo(order.getOrderNo())
					.filter(pg -> isFullyCanceled(order, payment, pg))
					.isPresent();
		} catch (PgUnavailableException e) {
			log.warn("주문 {} 환불 상태를 조회하지 못했습니다: {}", order.getOrderNo(), e.getMessage());
			return false;
		}
	}

	private boolean isFullyCanceled(Order order, Payment payment, PgPayment pg) {
		return pg.status() == PgStatus.CANCELED && pg.balanceAmount() == 0
				&& PgPaymentMatcher.isSamePayment(order, payment, pg);
	}

	private boolean isUncanceledPayment(Order order, PgPayment pg, Payment payment) {
		PgStatus expectedStatus = payment.getStatus() == PaymentStatus.WAITING_DEPOSIT
				? PgStatus.WAITING_FOR_DEPOSIT : PgStatus.DONE;
		return pg.status() == expectedStatus && pg.balanceAmount() == order.getTotalAmount()
				&& PgPaymentMatcher.isSamePayment(order, payment, pg);
	}

	private String newCancelIdempotencyKey() {
		return "cancel-" + UUID.randomUUID();
	}

	private String recoveryIdempotencyKey(Order order) {
		// 기존 장애 주문은 과거 취소 요청에 사용했던 키로 중복 환불을 막는다.
		return order.getCancelIdempotencyKey() == null
				? "cancel-" + order.getOrderNo() : order.getCancelIdempotencyKey();
	}

	private String cancellationReason(Order order) {
		return order.getCancelReason() == null ? CUSTOMER_CANCEL_REASON : order.getCancelReason();
	}

	private BusinessException pendingCancellation(String orderNo) {
		log.error("주문 {} 환불 상태 미확정. 주문은 배송 불가 상태로 유지합니다.", orderNo);
		return new BusinessException(ErrorCode.CANCEL_PENDING_CONFIRMATION);
	}
}
