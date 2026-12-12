package com.example.shopping.domain.order.dto.response;

import java.time.LocalDateTime;
import java.util.List;

import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponBenefitType;
import com.example.shopping.domain.benefit.entity.CouponType;
import com.example.shopping.domain.benefit.service.OrderBenefitService.CouponOption;
import com.example.shopping.domain.order.entity.Order;
import com.example.shopping.domain.order.entity.OrderItem;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 주문서 금액(#256, #283). 주문하면 이 금액으로 주문이 만들어진다(그사이 가격·설정·쿠폰이 바뀌지 않았다면).
 *
 * @param itemAmount                  상품 금액 합계(원)
 * @param discountAmount              할인 합계(원) = couponDiscountAmount + businessDiscountAmount + firstPurchaseDiscountAmount
 * @param shippingFee                 배송비(원). 할인 전 상품 금액으로 무료배송을 정하고, 제주·도서산간 추가 배송비가 들어 있다
 * @param remoteAreaFee               shippingFee에 들어 있는 제주·도서산간 추가 배송비(원). 우편번호를 보내지 않았으면 0
 * @param pointsUsed                  쓸 적립금(원)
 * @param totalAmount                 결제 금액(원) = itemAmount - discountAmount - pointsUsed + shippingFee
 * @param pointBalance                보유 적립금(원)
 * @param maxUsablePoints             이 주문에 쓸 수 있는 최대 적립금(원, "모두 사용" 버튼용). 보유 적립금, 할인 후 상품 금액,
 *                                    결제 금액이 100원 이상 남는 금액 중 가장 작은 값. 쿠폰과 적립금을 함께 쓸 수 없는데 쿠폰을 골랐으면 0
 * @param couponDiscountAmount        쿠폰 할인(원, #283). 상품 쿠폰과 주문 쿠폰을 더한 값
 * @param businessDiscountAmount      사업자 회원 할인(원, #283). 승인한 사업자 회원이 아니거나 할인이 꺼져 있으면 0
 * @param firstPurchaseDiscountAmount 첫 구매 할인(원, #283). 첫 구매가 아니거나 할인이 꺼져 있으면 0
 * @param items                       옵션마다 나눈 할인·적립금(#283). 요청의 items를 옵션 ID 순으로 정렬한 순서
 * @param availableCoupons            지금 쓸 수 있는 내 쿠폰과 이 주문에 쓸 수 있는지(#283). 최근에 받은 것부터
 * @param couponWithPointsAllowed     쿠폰과 적립금을 함께 쓸 수 있는지(쿠폰 설정, #283)
 * @param productAndOrderCouponAllowed 상품 쿠폰과 주문 쿠폰을 함께 쓸 수 있는지(쿠폰 설정, #283)
 */
public record OrderPreviewResponse(long itemAmount, long discountAmount, long shippingFee, long remoteAreaFee,
		long pointsUsed, long totalAmount, long pointBalance, long maxUsablePoints, long couponDiscountAmount,
		long businessDiscountAmount, long firstPurchaseDiscountAmount, List<Line> items,
		List<AvailableCoupon> availableCoupons, boolean couponWithPointsAllowed,
		boolean productAndOrderCouponAllowed) {

	/**
	 * 주문서의 옵션 하나(#283)
	 *
	 * @param skuId          옵션 ID
	 * @param amount         단가 × 수량(원)
	 * @param discountAmount 이 옵션에 나눈 할인(원)
	 * @param pointsAmount   이 옵션에 나눈 적립금(원)
	 * @param memberCouponId 이 옵션에 쓴 상품 쿠폰. 없으면 null
	 */
	@Schema(name = "OrderPreviewLine")
	public record Line(Long skuId, long amount, long discountAmount, long pointsAmount, Long memberCouponId) {

		static Line from(OrderItem item) {
			return new Line(item.getSkuId(), item.amount(), item.getDiscountAmount(), item.getPointsAmount(),
					item.getMemberCouponId());
		}
	}

	/**
	 * 주문서에서 고를 수 있는 쿠폰(#283)
	 *
	 * @param memberCouponId         받은 쿠폰 ID. 상품 쿠폰은 items[].memberCouponId, 주문 쿠폰은 memberCouponId로 보낸다
	 * @param couponId               쿠폰 ID(관리자 쿠폰)
	 * @param name                   쿠폰 이름
	 * @param couponType             쿠폰 종류. PRODUCT(상품 쿠폰, 옵션 하나에), ORDER(주문 쿠폰, 주문에 한 장)
	 * @param discountType           할인 방식. RATE(정률 %), AMOUNT(정액 원)
	 * @param discountValue          할인 값. RATE면 %, AMOUNT면 원
	 * @param maxDiscountAmount      최대 할인 금액(원). 없으면 null
	 * @param minOrderAmount         최소 주문 금액(원, 할인 전)
	 * @param expiresAt              이 시각까지 쓸 수 있다
	 * @param applicable             이 주문에 쓸 수 있는지
	 * @param unavailableReason      쓸 수 없는 까닭. COUPON_TARGET_MISMATCH(쓸 수 있는 상품이 없음),
	 *                               COUPON_MINIMUM_ORDER_NOT_MET(최소 주문 금액 미달), COUPON_MEMBER_TARGET_MISMATCH(회원 유형이 맞지 않음).
	 *                               쓸 수 있으면 null
	 * @param applicableSkuIds       쓸 수 있는 옵션 ID. 상품 쿠폰은 이 중 하나에 쓰고, 주문 쿠폰은 이 옵션들의 합계에 적용한다
	 * @param expectedDiscountAmount 이 쿠폰 한 장만 쓸 때의 할인(원). 상품 쿠폰은 가장 많이 깎이는 옵션 기준. 쓸 수 없으면 0
	 */
	@Schema(name = "OrderPreviewCoupon")
	public record AvailableCoupon(Long memberCouponId, Long couponId, String name, CouponType couponType,
			CouponBenefitType discountType, long discountValue, Long maxDiscountAmount, long minOrderAmount,
			LocalDateTime expiresAt, boolean applicable, String unavailableReason, List<Long> applicableSkuIds,
			long expectedDiscountAmount) {

		static AvailableCoupon from(CouponOption option) {
			Coupon coupon = option.memberCoupon().getCoupon();
			return new AvailableCoupon(option.memberCoupon().getId(), coupon.getId(), coupon.getName(),
					coupon.getCouponType(), coupon.getBenefitType(), coupon.getBenefitValue(),
					coupon.getMaxDiscountAmount(), coupon.getMinimumOrderAmount(),
					option.memberCoupon().getExpiresAt(), option.applicable(),
					option.unavailableReason() == null ? null : option.unavailableReason().name(),
					option.applicableSkuIds(), option.expectedDiscountAmount());
		}
	}

	/**
	 * 금액을 확정한(저장하지 않은) 주문으로 만든다.
	 *
	 * @param minPaymentAmount        쿠폰·적립금을 쓴 주문의 최소 결제 금액
	 * @param couponsUsed             쿠폰을 하나라도 골랐는지
	 * @param couponWithPointsAllowed 쿠폰과 적립금을 함께 쓸 수 있는지
	 */
	public static OrderPreviewResponse of(Order order, long pointBalance, long minPaymentAmount, boolean couponsUsed,
			boolean couponWithPointsAllowed, boolean productAndOrderCouponAllowed, List<CouponOption> coupons) {
		long afterDiscount = order.getItemAmount() - order.getDiscountAmount();
		long keepPayable = afterDiscount + order.getShippingFee() - minPaymentAmount;
		long maxUsablePoints = couponsUsed && !couponWithPointsAllowed ? 0
				: Math.max(0, Math.min(pointBalance, Math.min(afterDiscount, keepPayable)));
		return new OrderPreviewResponse(order.getItemAmount(), order.getDiscountAmount(), order.getShippingFee(),
				order.getRemoteAreaFee(), order.getPointsUsed(), order.getTotalAmount(), pointBalance,
				maxUsablePoints, order.getCouponDiscountAmount(), order.getBusinessDiscountAmount(),
				order.getFirstPurchaseDiscountAmount(), order.getItems().stream().map(Line::from).toList(),
				coupons.stream().map(AvailableCoupon::from).toList(), couponWithPointsAllowed,
				productAndOrderCouponAllowed);
	}
}
