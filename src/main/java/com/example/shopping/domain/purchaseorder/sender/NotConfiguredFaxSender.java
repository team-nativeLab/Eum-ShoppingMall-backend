package com.example.shopping.domain.purchaseorder.sender;

import org.springframework.stereotype.Component;

/** 팩스 대행사가 아직 정해지지 않았을 때 쓴다. 보내지 않는다. */
@Component
public class NotConfiguredFaxSender implements FaxSender {

	@Override
	public boolean isConfigured() {
		return false;
	}

	@Override
	public void send(String faxNumber, String title, String text) {
		throw new IllegalStateException("Fax provider is not configured");
	}
}
