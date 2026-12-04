package com.example.shopping.domain.claim.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 신청한 주문 품목과 수량(#258). 이름·단가는 주문할 때의 값을 옮겨 둔다. */
@Entity
@Table(name = "order_claim_item")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderClaimItem {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "claim_id")
	private OrderClaim claim;

	@Column(name = "order_item_id", nullable = false)
	private Long orderItemId;

	@Column(name = "product_id", nullable = false)
	private Long productId;

	@Column(name = "sku_id", nullable = false)
	private Long skuId;

	@Column(nullable = false, length = 200)
	private String productName;

	@Column(nullable = false, length = 100)
	private String optionName;

	@Column(nullable = false)
	private long orderPrice;

	@Column(nullable = false)
	private int quantity;

	static OrderClaimItem create(OrderClaim claim, Long orderItemId, Long productId, Long skuId, String productName,
			String optionName, long orderPrice, int quantity) {
		OrderClaimItem item = new OrderClaimItem();
		item.claim = claim;
		item.orderItemId = orderItemId;
		item.productId = productId;
		item.skuId = skuId;
		item.productName = productName;
		item.optionName = optionName;
		item.orderPrice = orderPrice;
		item.quantity = quantity;
		return item;
	}

	/** 이 품목의 상품 금액(단가 × 수량) */
	public long amount() {
		return Math.multiplyExact(orderPrice, quantity);
	}
}
