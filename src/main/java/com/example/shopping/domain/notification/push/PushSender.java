package com.example.shopping.domain.notification.push;

/** 기기 하나에 앱 푸시를 보낸다. */
public interface PushSender {

	/** FCM 서비스 계정 키가 설정돼 있는지. 없으면 푸시를 보내지 않는다(알림함에는 남는다). */
	boolean isConfigured();

	PushResult send(String token, PushMessage message);
}
