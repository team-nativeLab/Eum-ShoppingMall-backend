package com.example.shopping.domain.claim.service;

import java.math.BigInteger;
import java.util.List;

/**
 * 반품 환불 금액 계산(#258, #283).
 * <p>
 * 주문의 할인(쿠폰·사업자 회원·첫 구매)과 적립금(합쳐서 "혜택")을 반품 상품에 나눠 붙인다. 몫은 지금까지 반품한 양의 누적으로
 * 정하고(모두 반품하면 혜택 전부) 앞선 반품에 붙인 몫을 뺀다. 이렇게 하면 여러 번 나눠 반품해도 몫의 합계가 주문의 할인·적립금과
 * 정확히 맞고(마지막 반품이 나머지를 가져간다) 한 번의 환불이 음수가 되지 않는다.
 * <ul>
 * <li>누적 몫: 주문할 때 주문 상품마다 나눠 둔 할인·적립금이 있으면 상품마다 몫 × 반품 수량 / 수량(원 미만 버림)의 합이다. 그래서
 * 상품 쿠폰처럼 한 상품에만 붙은 할인은 그 상품을 반품할 때만 뺀다. 나눠 둔 몫의 합이 주문과 맞지 않으면(예전 주문) 혜택 × 누적 반품
 * 금액 / 주문 상품 금액이다.</li>
 * <li>결제 수단 환불 = 반품 상품 금액 - 혜택 몫 (+ 판매자 사유로 남은 상품을 모두 반품하면 처음 배송비)</li>
 * <li>적립금 환불 = 적립금 몫. 혜택 몫 안에서 적립금 몫을 먼저 정하고 나머지를 할인 몫(couponDiscountShare)으로 본다(할인은 돌려주지
 * 않는다).</li>
 * <li>반품 배송비(고객 부담일 때)는 결제 수단 환불에서 빼고, 모자라면 적립금 환불에서 뺀다. 그래도 모자라면 더 받지 않는다.</li>
 * </ul>
 */
public final class ReturnRefundCalculator {

	private ReturnRefundCalculator() {
	}

	/**
	 * @param itemAmount        주문 상품 금액 합계
	 * @param discountAmount    주문의 할인 합계(쿠폰·사업자 회원·첫 구매)
	 * @param pointsUsed        주문에 쓴 적립금
	 * @param orderShippingFee  주문의 배송비(추가 배송비 포함)
	 * @param returnedBefore    이전에 완료한 반품의 상품 금액 합계
	 * @param benefitBefore     이전 반품에 붙인 혜택 몫 합계(적립금 몫 + 쿠폰 할인 몫)
	 * @param pointsBefore      이전 반품에 붙인 적립금 몫 합계
	 * @param claimAmount       이번 반품의 상품 금액
	 * @param allReturned       이번 반품으로 주문 상품을 모두 반품하는지
	 * @param returnShippingFee 고객이 낼 반품 배송비. 판매자 사유면 0
	 * @param sellerFault       판매자 사유(상품 불량·오배송 등)인지
	 * @param lines             주문 상품마다 나눠 둔 할인·적립금과 반품 수량. 없으면 빈 목록(주문 전체 비율로 계산)
	 */
	public record Input(long itemAmount, long discountAmount, long pointsUsed, long orderShippingFee,
			long returnedBefore, long benefitBefore, long pointsBefore, long claimAmount, boolean allReturned,
			long returnShippingFee, boolean sellerFault, List<Line> lines) {

		/** 주문 상품마다 나눈 몫 없이 주문 전체 비율로 계산한다. */
		public Input(long itemAmount, long discountAmount, long pointsUsed, long orderShippingFee,
				long returnedBefore, long benefitBefore, long pointsBefore, long claimAmount, boolean allReturned,
				long returnShippingFee, boolean sellerFault) {
			this(itemAmount, discountAmount, pointsUsed, orderShippingFee, returnedBefore, benefitBefore, pointsBefore,
					claimAmount, allReturned, returnShippingFee, sellerFault, List.of());
		}
	}

	/**
	 * 주문 상품 하나(#283)
	 *
	 * @param discountAmount 주문할 때 이 상품에 나눈 할인
	 * @param pointsAmount   주문할 때 이 상품에 나눈 적립금
	 * @param quantity       주문 수량
	 * @param returnedBefore 앞서 반품을 마친 수량
	 * @param returning      이번에 반품하는 수량
	 */
	public record Line(long discountAmount, long pointsAmount, int quantity, int returnedBefore, int returning) {
	}

	/**
	 * @param refundAmount        결제 수단으로 돌려줄 금액
	 * @param refundPoints        적립금으로 돌려줄 금액
	 * @param pointsShare         이번 반품에 붙인 적립금 몫(배송비를 빼기 전)
	 * @param couponDiscountShare 이번 반품에 붙인 할인 몫(쿠폰·사업자 회원·첫 구매 할인)
	 * @param shippingFee         실제로 뺀 반품 배송비
	 * @param shippingFeeRefund   refundAmount에 들어 있는 처음 배송비
	 */
	public record Result(long refundAmount, long refundPoints, long pointsShare, long couponDiscountShare,
			long shippingFee, long shippingFeeRefund) {
	}

	public static Result calculate(Input in) {
		long returnedAfter = Math.addExact(in.returnedBefore(), in.claimAmount());
		long benefits = Math.addExact(in.discountAmount(), in.pointsUsed());
		boolean byLine = allocatedByLine(in);
		long benefitCumulative = byLine ? lineCumulative(in.lines(), true)
				: cumulative(benefits, returnedAfter, in.itemAmount(), in.allReturned());
		long pointsCumulative = byLine ? lineCumulative(in.lines(), false)
				: cumulative(in.pointsUsed(), returnedAfter, in.itemAmount(), in.allReturned());
		long benefitShare = clamp(benefitCumulative - in.benefitBefore(), 0, in.claimAmount());
		long pointsShare = clamp(pointsCumulative - in.pointsBefore(), 0, benefitShare);
		long couponDiscountShare = benefitShare - pointsShare;

		long shippingFeeRefund = in.allReturned() && in.sellerFault() ? in.orderShippingFee() : 0;
		long cash = in.claimAmount() - benefitShare + shippingFeeRefund;
		long fee = in.sellerFault() ? 0 : in.returnShippingFee();
		long feeFromCash = Math.min(fee, cash);
		long feeFromPoints = Math.min(fee - feeFromCash, pointsShare);
		return new Result(cash - feeFromCash, pointsShare - feeFromPoints, pointsShare, couponDiscountShare,
				feeFromCash + feeFromPoints, shippingFeeRefund);
	}

	/** 주문 상품마다 나눈 몫의 합이 주문의 할인·적립금과 맞는지. 맞을 때만 상품마다 계산한다. */
	private static boolean allocatedByLine(Input in) {
		if (in.lines().isEmpty()) {
			return false;
		}
		long discount = 0;
		long points = 0;
		for (Line line : in.lines()) {
			discount = Math.addExact(discount, line.discountAmount());
			points = Math.addExact(points, line.pointsAmount());
		}
		return discount == in.discountAmount() && points == in.pointsUsed();
	}

	/** 이번 반품까지 반품한 수량에 붙일 몫의 합. 모두 반품한 상품은 그 상품의 몫 전부다. */
	private static long lineCumulative(List<Line> lines, boolean withDiscount) {
		long total = 0;
		for (Line line : lines) {
			long share = withDiscount ? Math.addExact(line.discountAmount(), line.pointsAmount()) : line.pointsAmount();
			int returned = line.returnedBefore() + line.returning();
			total = Math.addExact(total, returned >= line.quantity() ? share
					: BigInteger.valueOf(share).multiply(BigInteger.valueOf(returned))
							.divide(BigInteger.valueOf(line.quantity())).longValueExact());
		}
		return total;
	}

	/** 누적 반품 금액에 붙일 몫. 모두 반품하면 전부다. */
	private static long cumulative(long total, long returned, long itemAmount, boolean allReturned) {
		if (allReturned || itemAmount <= 0 || returned >= itemAmount) {
			return total;
		}
		return BigInteger.valueOf(total).multiply(BigInteger.valueOf(returned))
				.divide(BigInteger.valueOf(itemAmount)).longValueExact();
	}

	private static long clamp(long value, long min, long max) {
		return Math.max(min, Math.min(value, max));
	}
}
