package com.example.shopping.domain.purchaseorder.entity;

import com.example.shopping.domain.order.entity.OrderStatus;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * 주문 라인의 발주 단계. API에는 소문자 값(waiting, sent, shipping, delivered)으로 나간다.
 * 배송중·배송완료는 주문 상태로만 정하고, 발주 전송 시각(sentAt)은 결제완료·상품준비중 주문에서만 단계를 바꾼다.
 */
public enum PurchaseStage {
	/** 결제완료·상품준비중이고 아직 발주를 보내지 않았다(수집 대상). */
	WAITING("waiting"),
	/** 결제완료·상품준비중이고 발주를 보냈다. */
	SENT("sent"),
	/** 주문이 배송중이다. */
	SHIPPING("shipping"),
	/** 주문이 배송완료다. */
	DELIVERED("delivered");

	private final String value;

	PurchaseStage(String value) {
		this.value = value;
	}

	@JsonValue
	public String value() {
		return value;
	}

	/** API 값(waiting 등)으로 찾는다. 없는 값이면 400(INVALID_INPUT) */
	public static PurchaseStage fromValue(String value) {
		for (PurchaseStage candidate : values()) {
			if (candidate.value.equals(value)) {
				return candidate;
			}
		}
		throw new BusinessException(ErrorCode.INVALID_INPUT);
	}

	/** 발주 관리 대상이 아닌 주문 상태면 null */
	public static PurchaseStage of(OrderStatus orderStatus, boolean sent) {
		return switch (orderStatus) {
			case DELIVERED -> DELIVERED;
			case SHIPPED -> SHIPPING;
			case PAID, PREPARING -> sent ? SENT : WAITING;
			default -> null;
		};
	}
}
