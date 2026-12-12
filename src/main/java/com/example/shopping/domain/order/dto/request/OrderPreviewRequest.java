package com.example.shopping.domain.order.dto.request;

import java.util.List;

import com.example.shopping.domain.cart.entity.CartItem;
import com.example.shopping.domain.order.dto.request.OrderCreateRequest.Item;
import com.example.shopping.domain.order.entity.Order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 주문서 금액 미리 계산(#256). 주문(POST /api/v1/orders)과 같은 계산·확인을 하지만 주문을 만들지 않고 재고·쿠폰·적립금도 잡지 않는다.
 *
 * @param items          주문할 옵션과 수량. 같은 옵션을 두 번 넣으면 400
 * @param zipCode        배송지 우편번호(숫자 5자리, 제주·도서산간 추가 배송비 계산). 아직 배송지를 고르지 않았으면 null
 * @param memberCouponId 쓸 주문 쿠폰(GET /api/v1/me/coupons의 id, couponType ORDER). 쓰지 않으면 null.
 *                       상품 쿠폰은 items[].memberCouponId로 보낸다(#283)
 * @param pointsToUse    쓸 적립금(원). 쓰지 않으면 0이나 null
 */
public record OrderPreviewRequest(
		@NotEmpty(message = "주문할 상품을 선택해 주세요.")
		@Size(max = CartItem.MAX_KINDS, message = "한 번에 50종까지 주문할 수 있습니다.")
		List<@NotNull(message = "주문할 상품을 확인해 주세요.") @Valid Item> items,

		@Pattern(regexp = "^\\d{5}$", message = "우편번호는 숫자 5자리여야 합니다.")
		String zipCode,

		@Positive(message = "쿠폰을 확인해 주세요.")
		Long memberCouponId,

		@PositiveOrZero(message = "사용할 적립금은 0원 이상이어야 합니다.")
		@Max(value = Order.MAX_TOTAL_AMOUNT, message = "사용할 적립금이 너무 큽니다.")
		Long pointsToUse) {

	/** 쓸 적립금. 보내지 않았으면 0 */
	public long points() {
		return pointsToUse == null ? 0 : pointsToUse;
	}
}
