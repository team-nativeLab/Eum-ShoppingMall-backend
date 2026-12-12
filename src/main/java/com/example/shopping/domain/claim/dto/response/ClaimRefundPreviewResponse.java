package com.example.shopping.domain.claim.dto.response;

import com.example.shopping.domain.claim.service.ReturnRefundCalculator;

/**
 * 반품 환불 예정 금액(#258). 완료(POST .../complete)할 때와 같은 계산이고 아무것도 저장하지 않는다.
 *
 * @param refundAmount          결제 수단으로 돌려줄 금액(원). shippingFeeRefund가 들어 있다
 * @param refundPoints          적립금으로 돌려줄 금액(원)
 * @param pointsShare           반품 상품에 나눠 붙인 적립금(원, 반품 배송비를 빼기 전)
 * @param couponDiscountShare   반품 상품에 나눠 붙인 할인(원, 쿠폰·사업자 회원·첫 구매 할인, #283). 돌려주지 않는다
 * @param returnShippingFee     환불에서 뺄 반품 배송비(원). 판매자 사유(buyerPaysShipping=false)면 0
 * @param shippingFeeRefund     refundAmount에 들어 있는 처음 배송비(원). 판매자 사유로 남은 상품을 모두 반품할 때만 0보다 크다
 * @param couponRestored        주문 상품을 모두 반품해 쓴 쿠폰을 돌려주는지. 쿠폰 설정에서 전체 반품 때 돌려주기(restoreOnFullReturn)를
 *                              껐으면 false
 * @param refundAccountRequired 가상계좌 결제라 환불 계좌로 돌려주는지
 * @param refundAccountSaved    고객이 신청할 때 보낸 환불 계좌가 있는지. refundAccountRequired인데 false면 완료할 때 refundAccount를 보낸다
 */
public record ClaimRefundPreviewResponse(long refundAmount, long refundPoints, long pointsShare,
		long couponDiscountShare, long returnShippingFee, long shippingFeeRefund, boolean couponRestored,
		boolean refundAccountRequired, boolean refundAccountSaved) {

	public static ClaimRefundPreviewResponse of(ReturnRefundCalculator.Result result, boolean couponRestored,
			boolean refundAccountRequired, boolean refundAccountSaved) {
		return new ClaimRefundPreviewResponse(result.refundAmount(), result.refundPoints(), result.pointsShare(),
				result.couponDiscountShare(), result.shippingFee(), result.shippingFeeRefund(), couponRestored,
				refundAccountRequired, refundAccountSaved);
	}
}
