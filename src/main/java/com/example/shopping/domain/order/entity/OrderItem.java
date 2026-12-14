package com.example.shopping.domain.order.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.example.shopping.domain.product.entity.ProductSku;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 상품명·옵션명·단가는 주문 시점 스냅샷이다. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderItem {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "order_id")
	private Order order;

	@Column(name = "sku_id", nullable = false)
	private Long skuId;

	// DB에 FK 제약(order_item.sku_id → product_sku.id)을 걸기 위한 읽기 전용 연관. 값은 위의 skuId로만 넣는다.
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "sku_id", insertable = false, updatable = false,
			foreignKey = @ForeignKey(name = "fk_oi_sku"))
	private ProductSku sku;

	@Column(nullable = false, length = 200)
	private String productName;

	@Column(nullable = false, length = 100)
	private String optionName;

	@Column(nullable = false)
	private long orderPrice;

	@Column(nullable = false)
	private int quantity;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 30)
	private OrderItemStatus status = OrderItemStatus.ORDERED;

	// 반품을 완료한 수량(#258). 모두 반품하면 상태가 RETURNED가 된다.
	@ColumnDefault("0")
	@Column(name = "returned_quantity", nullable = false)
	private int returnedQuantity;

	// 이 상품에 나눈 할인(쿠폰·사업자 회원·첫 구매 할인의 몫, #283). 반품 환불은 반품 수량만큼 이 몫을 뺀다.
	@ColumnDefault("0")
	@Column(name = "discount_amount", nullable = false)
	private long discountAmount;

	// 이 상품에 나눈 적립금(#283). 반품하면 반품 수량만큼 적립금으로 돌려준다.
	@ColumnDefault("0")
	@Column(name = "points_amount", nullable = false)
	private long pointsAmount;

	// 이 상품에 쓴 상품 쿠폰(받은 쿠폰 ID, #283). 쓰지 않았으면 null
	@Column(name = "member_coupon_id")
	private Long memberCouponId;

	// 발주처에 발주를 보낸 시각(발주 관리). 보내기 전이면 null이다. 한 번 정하면 다시 바꾸지 않으며,
	// 값은 조건부 갱신(PurchaseOrderLineRepository.markSent)으로만 넣어 같은 품목을 두 번 보내지 않게 한다.
	@Column(name = "purchase_sent_at")
	private LocalDateTime purchaseSentAt;

	static OrderItem create(Order order, Long skuId, String productName, String optionName, long orderPrice,
			int quantity) {
		OrderItem item = new OrderItem();
		item.order = order;
		item.skuId = skuId;
		item.productName = productName;
		item.optionName = optionName;
		item.orderPrice = orderPrice;
		item.quantity = quantity;
		return item;
	}

	/** 단가 × 수량 */
	public long amount() {
		return Math.multiplyExact(orderPrice, quantity);
	}

	/** 할인·적립금 몫을 반영한다(#283). 몫의 합이 이 상품의 금액을 넘으면 프로그래밍 오류다. */
	void applyBenefit(Benefit benefit) {
		long discount = benefit.discount();
		if (discount < 0 || benefit.points() < 0 || discount + benefit.points() > amount()) {
			throw new IllegalArgumentException("할인 몫이 상품 금액을 넘습니다.");
		}
		this.discountAmount = discount;
		this.pointsAmount = benefit.points();
		this.memberCouponId = benefit.memberCouponId();
	}

	/**
	 * 주문 상품 하나에 나눈 할인·적립금(#283)
	 *
	 * @param couponDiscount        쿠폰(상품 쿠폰 + 주문 쿠폰) 몫
	 * @param businessDiscount      사업자 회원 할인 몫
	 * @param firstPurchaseDiscount 첫 구매 할인 몫
	 * @param points                적립금 몫
	 * @param memberCouponId        이 상품에 쓴 상품 쿠폰. 없으면 null
	 */
	public record Benefit(long couponDiscount, long businessDiscount, long firstPurchaseDiscount, long points,
			Long memberCouponId) {

		public long discount() {
			return couponDiscount + businessDiscount + firstPurchaseDiscount;
		}
	}

	/** 아직 반품하지 않은 수량 */
	public int returnableQuantity() {
		return quantity - returnedQuantity;
	}

	/** 반품을 완료한 수량을 더한다(#258). 남은 수량보다 많으면 프로그래밍 오류다. */
	public void markReturned(int returned) {
		if (returned < 1 || returned > returnableQuantity()) {
			throw new IllegalStateException("반품 수량이 남은 수량을 넘습니다: " + returned + " > " + returnableQuantity());
		}
		returnedQuantity += returned;
		if (returnedQuantity == quantity) {
			status = OrderItemStatus.RETURNED;
		}
	}
}
