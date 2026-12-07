package com.example.shopping.domain.purchaseorder.entity;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * 발주처별 수집 창 상태. API에는 소문자 값(waiting, closed, auto_target, empty)으로 나간다.
 * <ul>
 * <li>waiting: 수집 중(마감 전). 발주처 미지정 묶음은 마감이 없어 수집 대상이 있으면 항상 waiting이다.</li>
 * <li>closed: 마감이 지나 수동으로 발주해야 한다.</li>
 * <li>auto_target: 마감이 지났고 자동 발주 대상으로 설정한 발주처다. 서버가 실제로 발주를 보내지는 않는다.</li>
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
