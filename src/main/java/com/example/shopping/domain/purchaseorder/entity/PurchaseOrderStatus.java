package com.example.shopping.domain.purchaseorder.entity;

import java.util.EnumSet;
import java.util.Set;

import com.example.shopping.domain.order.entity.OrderStatus;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * 발주 관리에 들어오는 주문 상태. API에는 소문자 값(paid, preparing, shipping, delivered)으로 나간다.
 * 결제 전(PENDING·PAYMENT_PROCESSING·WAITING_DEPOSIT), 취소 처리 중(CANCEL_REQUESTED), 취소·만료 주문은 들어오지 않는다.
 */
public enum PurchaseOrderStatus {
	PAID("paid", OrderStatus.PAID),
	PREPARING("preparing", OrderStatus.PREPARING),
	SHIPPING("shipping", OrderStatus.SHIPPED),
	DELIVERED("delivered", OrderStatus.DELIVERED);

	/** 발주 관리 대상 주문 상태 */
	public static final Set<OrderStatus> ORDER_STATUSES = EnumSet.of(OrderStatus.PAID, OrderStatus.PREPARING,
			OrderStatus.SHIPPED, OrderStatus.DELIVERED);

	private final String value;
	private final OrderStatus orderStatus;

	PurchaseOrderStatus(String value, OrderStatus orderStatus) {
		this.value = value;
		this.orderStatus = orderStatus;
	}

	@JsonValue
	public String value() {
		return value;
	}

	/** API 값(paid 등)으로 찾는다. 없는 값이면 400(INVALID_INPUT) */
	public static PurchaseOrderStatus fromValue(String value) {
		for (PurchaseOrderStatus candidate : values()) {
			if (candidate.value.equals(value)) {
				return candidate;
			}
		}
		throw new BusinessException(ErrorCode.INVALID_INPUT);
	}

	/** 발주 관리 대상이 아닌 주문 상태면 null */
	public static PurchaseOrderStatus of(OrderStatus status) {
		for (PurchaseOrderStatus candidate : values()) {
			if (candidate.orderStatus == status) {
				return candidate;
			}
		}
		return null;
	}
}
