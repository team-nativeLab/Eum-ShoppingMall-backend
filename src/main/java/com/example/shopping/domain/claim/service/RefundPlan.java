package com.example.shopping.domain.claim.service;

import java.time.LocalDateTime;

import com.example.shopping.domain.payment.gateway.RefundAccount;

/**
 * PG에 보낼 반품 환불(#258). 환불을 시작할 때(ClaimTxService.startRefund) 정해 신청에 저장한 값이라, 결과를 모를 때 보정 작업이
 * 같은 키·금액으로 다시 보낸다.
 *
 * @param claimId        신청 ID
 * @param orderNo        주문번호
 * @param orderTotal     주문의 결제 금액. PG 조회 결과가 이 주문의 결제인지 확인한다.
 * @param paymentKey     결제 키
 * @param refundAmount   결제 수단으로 돌려줄 금액. 0이면 PG를 부르지 않는다.
 * @param balanceBefore  환불을 요청할 때의 결제 잔액
 * @param idempotencyKey 멱등 키
 * @param accountRequired 입금까지 끝난 가상계좌라 환불받을 계좌가 있어야 하는지
 * @param refundAccount  환불받을 계좌. 필요 없으면 null. 보정 작업에서는 저장한 계좌가 없거나 풀 수 없어도 null이다.
 * @param requestedAt    환불을 요청한 시각
 */
public record RefundPlan(Long claimId, String orderNo, long orderTotal, String paymentKey, long refundAmount,
		long balanceBefore, String idempotencyKey, boolean accountRequired, RefundAccount refundAccount,
		LocalDateTime requestedAt) {

	/** 환불한 뒤 PG에 남아야 하는 결제 금액 */
	public long balanceAfter() {
		return balanceBefore - refundAmount;
	}

	/** 남은 결제 금액을 모두 돌려주는지. 부분 취소를 지원하지 않는 결제 수단도 되도록 금액 없이(전액) 취소한다. */
	public boolean refundsWholeBalance() {
		return refundAmount == balanceBefore;
	}

	@Override
	public String toString() {
		return "RefundPlan[claimId=" + claimId + ", orderNo=" + orderNo + ", refundAmount=" + refundAmount
				+ ", balanceBefore=" + balanceBefore + "]";
	}
}
