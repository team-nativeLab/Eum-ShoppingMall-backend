package com.example.shopping.domain.notification.push;

/** FCM 서비스 계정 키(FCM_SERVICE_ACCOUNT_BASE64)가 없을 때. 푸시를 보내지 않는다. */
public class NotConfiguredPushSender implements PushSender {

	@Override
	public boolean isConfigured() {
		return false;
	}

	@Override
	public PushResult send(String token, PushMessage message) {
		return PushResult.FAILED;
	}
}
