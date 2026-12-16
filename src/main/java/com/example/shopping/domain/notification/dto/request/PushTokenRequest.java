package com.example.shopping.domain.notification.dto.request;

import com.example.shopping.domain.notification.entity.PushPlatform;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 앱 푸시를 받을 기기 등록·갱신. 앱을 켤 때와 FCM 토큰이 바뀔 때마다 보낸다.
 *
 * @param deviceId 앱이 설치될 때 만든 기기 식별자(영문·숫자·-·_ 100자 이내, 예: UUID)
 * @param platform IOS, ANDROID
 * @param token    FCM 등록 토큰
 */
public record PushTokenRequest(
		@NotBlank @Size(max = 100) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String deviceId,
		@NotNull PushPlatform platform,
		@NotBlank @Size(max = 500) String token) {

	@Override
	public String toString() {
		return "PushTokenRequest[deviceId=" + deviceId + ", platform=" + platform + ", token=****]";
	}
}
