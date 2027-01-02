package com.example.shopping.domain.purchaseorder.entity;

import com.fasterxml.jackson.annotation.JsonValue;

/** 서버가 발주처에 보낸 결과(#314). API에는 소문자 값으로 나간다. */
public enum PurchaseDeliveryStatus {
	/** 보내는 중. 이 상태로 오래 남으면(보내다 서버가 꺼짐) UNKNOWN으로 바꾼다. */
	SENDING("sending"),
	/** 보냈다. */
	SENT("sent"),
	/** 보내지 못했다. 발주처에 가지 않은 것이 확실해 다시 보내도 된다. */
	FAILED("failed"),
	/** 갔는지 알 수 없다. 두 번 발주하지 않도록 서버가 스스로 다시 보내지 않는다. */
	UNKNOWN("unknown");

	private final String value;

	PurchaseDeliveryStatus(String value) {
		this.value = value;
	}

	@JsonValue
	public String value() {
		return value;
	}
}
