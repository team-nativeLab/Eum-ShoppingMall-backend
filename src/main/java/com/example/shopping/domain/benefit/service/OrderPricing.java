package com.example.shopping.domain.benefit.service;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.example.shopping.domain.benefit.entity.BusinessDiscountScope;
import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponPolicy;
import com.example.shopping.domain.benefit.entity.CouponType;
import com.example.shopping.domain.benefit.entity.DiscountMath;
import com.example.shopping.domain.benefit.entity.DiscountPolicy;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

/**
 * 주문 할인 계산(#283). 저장소를 쓰지 않는 계산만 한다(쿠폰·설정은 부르는 쪽이 읽어 넘긴다).
 * <p>
 * 순서: 사업자 회원 할인 → 상품 쿠폰(주문 상품 한 줄) → 주문 쿠폰(대상 상품 합계) → 첫 구매 할인 → 적립금.
 * 앞 단계에서 깎인 뒤 남은 금액에 다음 단계를 적용하고, 여러 줄에 나눌 금액은 남은 금액 비율로 나눈다(누적 몫 원 미만 버림,
 * 마지막 줄이 나머지). 그래서 줄마다 할인 + 적립금이 그 줄의 금액을 넘지 않고 합계가 주문의 금액과 정확히 맞는다.
 * <ul>
 * <li>자동으로 붙는 할인(사업자 회원·첫 구매)은 결제 금액이 최소 결제 금액 아래로 내려가지 않을 만큼만 준다.</li>
 * <li>쿠폰과 함께 쓰지 않는 자동 할인(couponStacking false)은 쿠폰을 하나라도 쓰면 빠진다.</li>
 * <li>최소 주문 금액은 할인 전 금액으로 본다. 상품 쿠폰은 그 줄의 금액, 주문 쿠폰은 대상 상품 금액의 합계, 첫 구매 할인은 상품 금액 합계</li>
 * </ul>
 */
public final class OrderPricing {

	private OrderPricing() {
	}

	/**
	 * 주문 상품 한 줄
	 *
	 * @param productId     상품 ID
	 * @param categoryChain 상품의 카테고리와 그 위 카테고리 ID 모두. 카테고리가 없으면 빈 집합
	 * @param amount        단가 × 수량(원)
	 */
	public record Line(Long productId, Set<Long> categoryChain, long amount) {
	}

	/**
	 * 쓸 쿠폰. 받은 쿠폰 ID와 쿠폰(관리자 쿠폰)
	 */
	public record CouponUse(Long memberCouponId, Coupon coupon) {
	}

	/**
	 * 계산에 필요한 것
	 *
	 * @param lines                 주문 상품
	 * @param productCoupons        줄마다(lines와 같은 순서) 쓸 상품 쿠폰. 없으면 null
	 * @param orderCoupon           쓸 주문 쿠폰. 없으면 null
	 * @param points                쓸 적립금(원)
	 * @param shippingFee           배송비(원, 할인 전 금액으로 정한 값)
	 * @param approvedBusiness      승인한 사업자 회원인지
	 * @param firstPurchaseEligible 첫 구매 할인을 받을 수 있는 회원인지
	 * @param minPaymentAmount      최소 결제 금액(원)
	 */
	public record Input(List<Line> lines, List<CouponUse> productCoupons, CouponUse orderCoupon, long points,
			long shippingFee, DiscountPolicy discountPolicy, CouponPolicy couponPolicy, boolean approvedBusiness,
			boolean firstPurchaseEligible, long minPaymentAmount) {
	}

	/**
	 * 줄마다 나눈 금액
	 *
	 * @param couponDiscount        상품 쿠폰 + 주문 쿠폰 몫
	 * @param businessDiscount      사업자 회원 할인 몫
	 * @param firstPurchaseDiscount 첫 구매 할인 몫
	 * @param points                적립금 몫
	 * @param memberCouponId        이 줄에 쓴 상품 쿠폰. 없으면 null
	 */
	public record LineResult(long couponDiscount, long businessDiscount, long firstPurchaseDiscount, long points,
			Long memberCouponId) {

		/** 이 줄의 할인 합계 */
		public long discount() {
			return couponDiscount + businessDiscount + firstPurchaseDiscount;
		}
	}

	/**
	 * 계산 결과
	 *
	 * @param lines                 줄마다 나눈 금액(lines와 같은 순서)
	 * @param orderCouponId         쓴 주문 쿠폰. 없으면 null
	 * @param couponsUsed           쿠폰을 하나라도 쓰는지
	 */
	public record Result(List<LineResult> lines, Long orderCouponId, boolean couponsUsed) {

		public long couponDiscount() {
			return lines.stream().mapToLong(LineResult::couponDiscount).sum();
		}

		public long businessDiscount() {
			return lines.stream().mapToLong(LineResult::businessDiscount).sum();
		}

		public long firstPurchaseDiscount() {
			return lines.stream().mapToLong(LineResult::firstPurchaseDiscount).sum();
		}

		public long discount() {
			return couponDiscount() + businessDiscount() + firstPurchaseDiscount();
		}

		public long points() {
			return lines.stream().mapToLong(LineResult::points).sum();
		}

		/** 쓸 받은 쿠폰 ID 모두(상품 쿠폰과 주문 쿠폰) */
		public List<Long> memberCouponIds() {
			List<Long> ids = new ArrayList<>();
			lines.stream().map(LineResult::memberCouponId).filter(id -> id != null).forEach(ids::add);
			if (orderCouponId != null) {
				ids.add(orderCouponId);
			}
			return ids;
		}
	}

	public static Result calculate(Input in) {
		int n = in.lines().size();
		long[] amount = new long[n];
		long[] remaining = new long[n];
		for (int i = 0; i < n; i++) {
			amount[i] = in.lines().get(i).amount();
			remaining[i] = amount[i];
		}
		long[] coupon = new long[n];
		long[] business = new long[n];
		long[] first = new long[n];
		long[] points = new long[n];
		Long[] productCouponIds = new Long[n];

		boolean productCouponsUsed = in.productCoupons() != null
				&& in.productCoupons().stream().anyMatch(use -> use != null);
		boolean couponsUsed = productCouponsUsed || in.orderCoupon() != null;
		if (productCouponsUsed && in.orderCoupon() != null && !in.couponPolicy().isAllowProductAndOrderCoupon()) {
			throw new BusinessException(ErrorCode.COUPON_NOT_COMBINABLE);
		}
		if (in.points() > 0 && couponsUsed && !in.couponPolicy().isAllowCouponWithPoints()) {
			throw new BusinessException(ErrorCode.COUPON_WITH_POINTS_NOT_ALLOWED);
		}
		DiscountPolicy policy = in.discountPolicy();

		// 1. 사업자 회원 할인
		if (policy.isBusinessDiscountEnabled() && in.approvedBusiness()
				&& (policy.isBusinessCouponStacking() || !couponsUsed)) {
			long[] weights = new long[n];
			long eligibleSum = 0;
			for (int i = 0; i < n; i++) {
				Line line = in.lines().get(i);
				boolean eligible = policy.getBusinessDiscountScope() == BusinessDiscountScope.ALL
						|| line.categoryChain().stream().anyMatch(policy.getBusinessCategoryIds()::contains);
				if (eligible) {
					weights[i] = remaining[i];
					eligibleSum = Math.addExact(eligibleSum, amount[i]);
				}
			}
			long total = multiplyDivide(eligibleSum, policy.getBusinessDiscountRate(), 100);
			total = Math.min(total, payableRoom(remaining, in.shippingFee(), in.minPaymentAmount()));
			apply(allocate(total, weights), business, remaining);
		}

		// 2. 상품 쿠폰
		for (int i = 0; in.productCoupons() != null && i < n; i++) {
			CouponUse use = in.productCoupons().get(i);
			if (use == null) {
				continue;
			}
			Coupon c = use.coupon();
			Line line = in.lines().get(i);
			if (c.getCouponType() != CouponType.PRODUCT) {
				throw new BusinessException(ErrorCode.COUPON_TYPE_MISMATCH);
			}
			if (!c.appliesTo(line.productId(), line.categoryChain())) {
				throw new BusinessException(ErrorCode.COUPON_TARGET_MISMATCH);
			}
			if (amount[i] < c.getMinimumOrderAmount()) {
				throw new BusinessException(ErrorCode.COUPON_MINIMUM_ORDER_NOT_MET);
			}
			long discount = c.discountFor(remaining[i]);
			coupon[i] += discount;
			remaining[i] -= discount;
			productCouponIds[i] = use.memberCouponId();
		}

		// 3. 주문 쿠폰
		if (in.orderCoupon() != null) {
			Coupon c = in.orderCoupon().coupon();
			if (c.getCouponType() != CouponType.ORDER) {
				throw new BusinessException(ErrorCode.COUPON_TYPE_MISMATCH);
			}
			long[] weights = new long[n];
			long eligibleSum = 0;
			long base = 0;
			boolean any = false;
			for (int i = 0; i < n; i++) {
				Line line = in.lines().get(i);
				if (c.appliesTo(line.productId(), line.categoryChain())) {
					any = true;
					weights[i] = remaining[i];
					eligibleSum = Math.addExact(eligibleSum, amount[i]);
					base = Math.addExact(base, remaining[i]);
				}
			}
			if (!any) {
				throw new BusinessException(ErrorCode.COUPON_TARGET_MISMATCH);
			}
			if (eligibleSum < c.getMinimumOrderAmount()) {
				throw new BusinessException(ErrorCode.COUPON_MINIMUM_ORDER_NOT_MET);
			}
			apply(allocate(c.discountFor(base), weights), coupon, remaining);
		}

		// 4. 첫 구매 할인
		long itemAmount = sum(amount);
		if (policy.isFirstPurchaseEnabled() && in.firstPurchaseEligible()
				&& (policy.isFirstPurchaseCouponStacking() || !couponsUsed)
				&& itemAmount >= policy.getFirstPurchaseMinimumOrderAmount()) {
			long base = sum(remaining);
			long total = Math.min(policy.firstPurchaseDiscountFor(base),
					payableRoom(remaining, in.shippingFee(), in.minPaymentAmount()));
			apply(allocate(total, remaining.clone()), first, remaining);
		}

		// 5. 적립금
		if (in.points() < 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		if (in.points() > sum(remaining)) {
			throw new BusinessException(ErrorCode.POINTS_EXCEED_ORDER);
		}
		apply(allocate(in.points(), remaining.clone()), points, remaining);

		List<LineResult> results = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			results.add(new LineResult(coupon[i], business[i], first[i], points[i], productCouponIds[i]));
		}
		return new Result(results, in.orderCoupon() == null ? null : in.orderCoupon().memberCouponId(), couponsUsed);
	}

	/**
	 * total을 weights 비율로 나눈다. 누적 몫(total × 누적 무게 / 전체 무게, 원 미만 버림)의 차이라 합계가 total과 같고,
	 * total이 전체 무게 이하이면 각 몫이 그 무게를 넘지 않는다.
	 */
	public static long[] allocate(long total, long[] weights) {
		long[] shares = new long[weights.length];
		long weightSum = sum(weights);
		if (total <= 0 || weightSum <= 0) {
			return shares;
		}
		if (total > weightSum) {
			throw new IllegalArgumentException("나눌 금액이 무게 합계보다 큽니다: " + total + " > " + weightSum);
		}
		BigInteger bigTotal = BigInteger.valueOf(total);
		BigInteger bigSum = BigInteger.valueOf(weightSum);
		long cumulativeWeight = 0;
		long previous = 0;
		for (int i = 0; i < weights.length; i++) {
			cumulativeWeight += weights[i];
			long cumulative = bigTotal.multiply(BigInteger.valueOf(cumulativeWeight)).divide(bigSum).longValueExact();
			shares[i] = cumulative - previous;
			previous = cumulative;
		}
		return shares;
	}

	/** 결제 금액이 최소 결제 금액 아래로 내려가지 않게 더 깎을 수 있는 금액 */
	private static long payableRoom(long[] remaining, long shippingFee, long minPaymentAmount) {
		return Math.max(0, Math.min(sum(remaining), sum(remaining) + shippingFee - minPaymentAmount));
	}

	private static void apply(long[] shares, long[] target, long[] remaining) {
		for (int i = 0; i < shares.length; i++) {
			target[i] += shares[i];
			remaining[i] -= shares[i];
		}
	}

	private static long multiplyDivide(long value, long multiplier, long divisor) {
		return BigInteger.valueOf(value).multiply(BigInteger.valueOf(multiplier)).divide(BigInteger.valueOf(divisor))
				.longValueExact();
	}

	private static long sum(long[] values) {
		long total = 0;
		for (long value : values) {
			total = Math.addExact(total, value);
		}
		return total;
	}
}
