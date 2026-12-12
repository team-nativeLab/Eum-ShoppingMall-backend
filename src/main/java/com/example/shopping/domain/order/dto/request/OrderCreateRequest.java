package com.example.shopping.domain.order.dto.request;

import java.util.List;

import com.example.shopping.domain.cart.entity.CartItem;
import com.example.shopping.domain.order.entity.Order;
import com.example.shopping.domain.product.entity.ProductSku;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 주문할 품목과 배송지를 한 번에 보낸다. 서버는 요청에 담긴 내용만으로 주문을 만들고, 금액은 DB의 현재 가격으로 계산한다.
 * 결제 금액(응답의 amount) = 상품 금액(옵션 판매가 × 수량의 합계) - 할인(사업자 회원·쿠폰·첫 구매) - 적립금 + 배송비(#256, #283).
 * 배송비(무료배송 기준 포함)는 할인 전 상품 금액으로 정하고 제주·도서산간 추가 배송비를 더한다.
 * 같은 계산을 POST /api/v1/orders/preview로 미리 볼 수 있다.
 * 결제 수단(카드·계좌이체·가상계좌·휴대폰)은 토스페이먼츠 결제창에서 고르므로 이 요청에 없다.
 * 다음 단계: 응답의 orderNo·orderName·amount로 결제창을 띄우고, 성공 주소로 돌아오면 POST /api/v1/payments/confirm.
 *
 * @param items          주문할 옵션과 수량. 장바구니에 없는 옵션도 된다(바로 구매). 같은 옵션을 두 번 넣으면 400
 * @param delivery       배송지와 배송 요청 사항
 * @param memberCouponId 쓸 주문 쿠폰(GET /api/v1/me/coupons의 id, couponType ORDER). 주문 한 건에 한 장. 쓰지 않으면 null.
 *                       상품 쿠폰은 items[].memberCouponId로 보낸다(#283)
 * @param pointsToUse    쓸 적립금(원). 할인 후 상품 금액과 보유 적립금까지 쓸 수 있다. 쓰지 않으면 0이나 null.
 *                       쿠폰·적립금을 뺀 결제 금액이 100원보다 적으면 400(ORDER_PAYMENT_AMOUNT_TOO_SMALL)
 */
public record OrderCreateRequest(
		@NotEmpty(message = "주문할 상품을 선택해 주세요.")
		@Size(max = CartItem.MAX_KINDS, message = "한 번에 50종까지 주문할 수 있습니다.")
		List<@NotNull(message = "주문할 상품을 확인해 주세요.") @Valid Item> items,

		@NotNull(message = "배송지를 입력해 주세요.")
		@Valid
		DeliveryRequest delivery,

		@Positive(message = "쿠폰을 확인해 주세요.")
		Long memberCouponId,

		@PositiveOrZero(message = "사용할 적립금은 0원 이상이어야 합니다.")
		@Max(value = Order.MAX_TOTAL_AMOUNT, message = "사용할 적립금이 너무 큽니다.")
		Long pointsToUse) {

	/** 쓸 적립금. 보내지 않았으면 0 */
	public long points() {
		return pointsToUse == null ? 0 : pointsToUse;
	}

	/**
	 * 주문할 품목
	 *
	 * @param skuId          옵션(SKU) ID
	 * @param quantity       수량(1 이상)
	 * @param memberCouponId 이 옵션에 쓸 상품 쿠폰(받은 쿠폰 ID, couponType PRODUCT, #283). 옵션마다 한 장. 쓰지 않으면 null.
	 *                       같은 쿠폰을 두 곳에 쓰면 400(INVALID_INPUT)
	 */
	@Schema(name = "OrderItemRequest")
	public record Item(
			@NotNull(message = "옵션을 선택해 주세요.")
			Long skuId,

			@NotNull(message = "수량을 입력해 주세요.")
			@Positive(message = "수량은 1개 이상이어야 합니다.")
			@Max(value = ProductSku.MAX_STOCK, message = "재고가 부족합니다.")
			Integer quantity,

			@Positive(message = "쿠폰을 확인해 주세요.")
			Long memberCouponId) {
	}
}
