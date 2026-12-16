package com.example.shopping.domain.notification.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.notification.dto.request.PushTokenRequest;
import com.example.shopping.domain.notification.service.PushTokenService;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 앱 푸시를 받을 기기(FCM 등록 토큰). 앱만 쓴다. */
@Tag(name = "알림")
@RestController
@RequestMapping("/api/v1/me/push-tokens")
@RequiredArgsConstructor
public class PushTokenController {

	private final PushTokenService pushTokenService;

	/**
	 * 기기 등록·갱신. 로그인한 뒤, 앱을 켤 때, FCM 토큰이 바뀔 때마다 보낸다. 같은 기기 식별자면 덮어쓰고,
	 * 다른 계정으로 로그인한 기기면 이 계정으로 옮긴다. 270일 동안 다시 등록하지 않은 기기는 지운다.
	 */
	@PutMapping
	public ApiResponse<Void> register(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PushTokenRequest request) {
		pushTokenService.register(CurrentMember.id(jwt), request);
		return ApiResponse.ok(null);
	}

	/**
	 * 기기 해제. 로그아웃하기 전에 보낸다(로그아웃한 기기로 푸시가 가지 않게). 등록하지 않은 기기여도 200이다.
	 *
	 * @param deviceId 등록할 때 보낸 기기 식별자
	 */
	@DeleteMapping("/{deviceId}")
	public ApiResponse<Void> unregister(@AuthenticationPrincipal Jwt jwt, @PathVariable String deviceId) {
		pushTokenService.unregister(CurrentMember.id(jwt), deviceId);
		return ApiResponse.ok(null);
	}
}
