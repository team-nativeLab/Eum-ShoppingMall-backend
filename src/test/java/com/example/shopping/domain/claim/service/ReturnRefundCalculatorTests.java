package com.example.shopping.domain.claim.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.example.shopping.domain.claim.service.ReturnRefundCalculator.Input;
import com.example.shopping.domain.claim.service.ReturnRefundCalculator.Result;

/** 반품 환불 계산(#258): 쿠폰 할인·적립금 나눠 붙이기, 반품 배송비, 처음 배송비 */
class ReturnRefundCalculatorTests {

	// 상품 30,000원(10,000원 + 20,000원), 쿠폰 할인 3,000원, 적립금 2,000원, 배송비 3,000원 → 결제 28,000원
	private static final long ITEMS = 30_000;
	private static final long DISCOUNT = 3_000;
	private static final long POINTS = 2_000;
	private static final long SHIPPING = 3_000;

	@Test
	void 나눠_반품하면_혜택을_상품_금액_비율로_붙이고_마지막_반품이_나머지를_가져간다() {
		// 10,000원 반품: 혜택 5,000원 × 1/3 = 1,666원(버림), 그중 적립금 2,000원 × 1/3 = 666원
		Result first = ReturnRefundCalculator.calculate(new Input(ITEMS, DISCOUNT, POINTS, SHIPPING,
				0, 0, 0, 10_000, false, 3_000, false));
		assertThat(first).isEqualTo(new Result(10_000 - 1_666 - 3_000, 666, 666, 1_000, 3_000, 0));

		// 남은 20,000원 반품: 나머지 혜택 3,334원, 적립금 1,334원
		Result second = ReturnRefundCalculator.calculate(new Input(ITEMS, DISCOUNT, POINTS, SHIPPING,
				10_000, 1_666, 666, 20_000, true, 3_000, false));
		assertThat(second).isEqualTo(new Result(20_000 - 3_334 - 3_000, 1_334, 1_334, 2_000, 3_000, 0));

		// 합치면 쿠폰 할인·적립금과 정확히 맞고, 결제 금액(28,000원)에서 처음 배송비와 반품 배송비 두 번만 빠진다.
		assertThat(first.pointsShare() + second.pointsShare()).isEqualTo(POINTS);
		assertThat(first.couponDiscountShare() + second.couponDiscountShare()).isEqualTo(DISCOUNT);
		assertThat(first.refundAmount() + second.refundAmount()).isEqualTo(28_000 - SHIPPING - 2 * 3_000);
	}

	@Test
	void 판매자_사유로_모두_반품하면_반품_배송비를_빼지_않고_처음_배송비까지_돌려준다() {
		Result result = ReturnRefundCalculator.calculate(new Input(ITEMS, DISCOUNT, POINTS, SHIPPING,
				0, 0, 0, ITEMS, true, 3_000, true));

		assertThat(result).isEqualTo(new Result(ITEMS - DISCOUNT - POINTS + SHIPPING, POINTS, POINTS, DISCOUNT, 0,
				SHIPPING));
	}

	@Test
	void 판매자_사유라도_일부만_반품하면_처음_배송비는_돌려주지_않는다() {
		Result result = ReturnRefundCalculator.calculate(new Input(ITEMS, 0, 0, SHIPPING,
				0, 0, 0, 10_000, false, 3_000, true));

		assertThat(result).isEqualTo(new Result(10_000, 0, 0, 0, 0, 0));
	}

	@Test
	void 반품_배송비가_결제_수단_환불보다_크면_적립금_환불에서_빼고_그래도_모자라면_더_받지_않는다() {
		// 상품 10,000원을 적립금 9,900원으로 사고 결제 3,100원(배송비 3,000원 포함). 반품 배송비 5,000원
		Result points = ReturnRefundCalculator.calculate(new Input(10_000, 0, 9_900, 3_000,
				0, 0, 0, 10_000, true, 5_000, false));
		assertThat(points).isEqualTo(new Result(0, 9_900 - 4_900, 9_900, 0, 5_000, 0));

		// 혜택 없이 10,000원을 반품하는데 반품 배송비가 20,000원이면 10,000원만 뺀다.
		Result capped = ReturnRefundCalculator.calculate(new Input(10_000, 0, 0, 0,
				0, 0, 0, 10_000, true, 20_000, false));
		assertThat(capped).isEqualTo(new Result(0, 0, 0, 0, 10_000, 0));
	}
}
