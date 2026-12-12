package com.example.shopping.domain.claim.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.shopping.domain.claim.service.ReturnRefundCalculator.Input;
import com.example.shopping.domain.claim.service.ReturnRefundCalculator.Line;
import com.example.shopping.domain.claim.service.ReturnRefundCalculator.Result;

/** 반품 환불 계산(#258, #283): 할인·적립금 나눠 붙이기(주문 상품마다 나눈 몫 또는 주문 전체 비율), 반품 배송비, 처음 배송비 */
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

	@Test
	void 주문_상품마다_나눈_몫이_있으면_반품한_상품에_붙은_할인과_적립금만_뺀다() {
		// 상품 A 10,000원, B 20,000원. B에만 상품 쿠폰 4,000원, 적립금 1,000원은 할인 뒤 금액 비율로 A 384원·B 616원
		// A만 반품(고객 사유): A의 적립금 몫 384원만 뺀다. 주문 전체 비율이었다면 혜택 5,000원 × 1/3 = 1,666원을 뺐다.
		Result first = ReturnRefundCalculator.calculate(new Input(ITEMS, 4_000, 1_000, SHIPPING,
				0, 0, 0, 10_000, false, 3_000, false,
				List.of(new Line(0, 384, 1, 0, 1), new Line(4_000, 616, 1, 0, 0))));
		assertThat(first).isEqualTo(new Result(10_000 - 384 - 3_000, 384, 384, 0, 3_000, 0));

		// 남은 B를 판매자 사유로 반품: 상품 쿠폰 4,000원과 적립금 616원을 빼고 처음 배송비를 돌려준다.
		Result second = ReturnRefundCalculator.calculate(new Input(ITEMS, 4_000, 1_000, SHIPPING,
				10_000, 384, 384, 20_000, true, 3_000, true,
				List.of(new Line(0, 384, 1, 1, 0), new Line(4_000, 616, 1, 0, 1))));
		assertThat(second).isEqualTo(new Result(20_000 - 4_616 + SHIPPING, 616, 616, 4_000, 0, SHIPPING));
		assertThat(first.pointsShare() + second.pointsShare()).isEqualTo(1_000);
		assertThat(first.couponDiscountShare() + second.couponDiscountShare()).isEqualTo(4_000);
	}

	@Test
	void 한_상품을_나눠_반품하면_수량_비율로_붙이고_나눈_몫이_주문과_맞지_않으면_주문_전체_비율로_계산한다() {
		// 10,000원 × 3개, 할인 1,000원, 적립금 500원. 1개 반품: 혜택 1,500원 × 1/3 = 500원(적립금 166원)
		Result first = ReturnRefundCalculator.calculate(new Input(ITEMS, 1_000, 500, 0,
				0, 0, 0, 10_000, false, 0, false, List.of(new Line(1_000, 500, 3, 0, 1))));
		assertThat(first).isEqualTo(new Result(10_000 - 500, 166, 166, 334, 0, 0));
		// 남은 2개 반품: 나머지 혜택 1,000원(적립금 334원)
		Result rest = ReturnRefundCalculator.calculate(new Input(ITEMS, 1_000, 500, 0,
				10_000, 500, 166, 20_000, true, 0, false, List.of(new Line(1_000, 500, 3, 1, 2))));
		assertThat(rest).isEqualTo(new Result(20_000 - 1_000, 334, 334, 666, 0, 0));

		// 나눈 몫의 합(0원)이 주문의 할인(3,000원)과 맞지 않으면 주문 전체 비율(1/3)로 계산한다.
		Result legacy = ReturnRefundCalculator.calculate(new Input(ITEMS, 3_000, 0, 0,
				0, 0, 0, 10_000, false, 0, false, List.of(new Line(0, 0, 1, 0, 1), new Line(0, 0, 1, 0, 0))));
		assertThat(legacy).isEqualTo(new Result(10_000 - 1_000, 0, 0, 1_000, 0, 0));
	}
}
