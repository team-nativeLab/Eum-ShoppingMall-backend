package com.example.shopping.domain.notification.push;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/**
 * 앱 푸시 발송기. FCM_SERVICE_ACCOUNT_BASE64(서비스 계정 키 파일을 base64로 바꾼 값, JSON 그대로도 받는다)가 있으면 FCM으로 보내고,
 * 없으면 보내지 않는다. 키 값이 잘못됐으면 서버가 뜨지 않고 이유를 알려 준다.
 */
@Configuration
public class PushConfig {

	@Bean
	PushSender pushSender(@Value("${app.notification.fcm.service-account-base64:}") String serviceAccount) {
		if (!StringUtils.hasText(serviceAccount)) {
			return new NotConfiguredPushSender();
		}
		String value = serviceAccount.strip();
		String json;
		if (value.startsWith("{")) {
			json = value;
		} else {
			try {
				json = new String(Base64.getMimeDecoder().decode(value), StandardCharsets.UTF_8);
			} catch (IllegalArgumentException e) {
				throw new IllegalStateException("FCM_SERVICE_ACCOUNT_BASE64를 base64로 읽을 수 없습니다.");
			}
		}
		return new FcmPushSender(restClient(), Clock.systemUTC(), json, "https://fcm.googleapis.com");
	}

	private static RestClient restClient() {
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
		requestFactory.setReadTimeout(Duration.ofSeconds(5));
		return RestClient.builder().requestFactory(requestFactory).build();
	}
}
