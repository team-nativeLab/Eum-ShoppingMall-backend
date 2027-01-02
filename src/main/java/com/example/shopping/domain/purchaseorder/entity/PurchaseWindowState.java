package com.example.shopping.domain.purchaseorder.entity;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * 발주처별 수집 창 상태. API에는 소문자 값(waiting, closed, auto_target, empty)으로 나간다.
 * <ul>
 * <li>waiting: 수집 중(마감 전). 발주처 미지정 묶음은 마감이 없어 수집 대상이 있으면 항상 waiting이다.</li>
 * <li>closed: 마감이 지나 수동으로 발주해야 한다. 모든 발주처를 자동 발주로 처리하면서(#314) 더 나오지 않는다.</li>
 * <li>auto_target: 마감이 지나 서버가 자동으로 보낸다(#314). 보내지 못한 라인이 남아 있으면 계속 이 상태다.</li>
 * <li>empty: 수집 대상(waiting 라인)이 없다.</li>
 * </ul>
 */
public enum PurchaseWindowState {
	WAITING("waiting"), CLOSED("closed"), AUTO_TARGET("auto_target"), EMPTY("empty");

	private final String value;

	PurchaseWindowState(String value) {
		this.value = value;
	}

	@JsonValue
	public String value() {
		return value;
	}
}
