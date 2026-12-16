package com.example.shopping.domain.notification.push;

public enum PushResult {
	/** 보냈다 */
	SENT,
	/** 앱이 지워졌거나 만료된 토큰. 다시 보내지 않도록 지운다. */
	INVALID_TOKEN,
	/** 보내지 못했다(네트워크·FCM 오류). 알림함에는 남아 있으므로 다시 보내지 않는다. */
	FAILED
}
