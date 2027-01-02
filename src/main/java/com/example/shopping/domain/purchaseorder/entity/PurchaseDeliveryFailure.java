package com.example.shopping.domain.purchaseorder.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 발주를 보내지 못한 이유(#314) */
@Getter
@RequiredArgsConstructor
public enum PurchaseDeliveryFailure {
	/** 서버에 메일 설정이 없다. */
	EMAIL_NOT_CONFIGURED(true),
	/** 서버에 팩스 업체 설정이 없다. */
	FAX_NOT_CONFIGURED(true),
	/** 발주처에 주문을 받을 이메일이나 팩스 번호가 없다. */
	ORDER_CONTACT_MISSING(true),
	/** 메일 서버나 팩스 업체가 받지 않았다. */
	SEND_REJECTED(false),
	/** 보내는 중에 응답이 끊겨 갔는지 알 수 없다. */
	RESULT_UNKNOWN(false);

	/** 보내 보기 전에 막혔는지. 시도 횟수를 세지 않고, 설정이나 연락처를 채우면 스스로 다시 보낸다. */
	private final boolean blocked;
}
