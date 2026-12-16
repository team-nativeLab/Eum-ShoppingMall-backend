package com.example.shopping.domain.notification.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.notification.dto.request.NotificationSettingRequest;
import com.example.shopping.domain.notification.dto.response.NotificationSettingResponse;
import com.example.shopping.domain.notification.service.NotificationSettingService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 앱 푸시 수신 설정. 기본값은 주문·배송, 취소·반품·교환, 문의 답변은 받고 광고성 푸시는 받지 않는다.
 * 마케팅 정보 수신 동의(PUT /api/v1/me/marketing-consent)는 약관 동의 기록이고, 이 설정과 따로 관리한다.
 */
@Tag(name = "알림")
@RestController
@RequestMapping("/api/v1/me/notification-settings")
@RequiredArgsConstructor
public class NotificationSettingController {

	private final NotificationSettingService notificationSettingService;

	/** 내 앱 푸시 수신 설정 */
	@GetMapping
	public ApiResponse<NotificationSettingResponse> get(@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(notificationSettingService.get(CurrentMember.id(jwt)));
	}

	/** 수신 설정 변경. 네 항목을 모두 보낸다. 광고성 푸시를 켜려면 먼저 마케팅 정보 수신에 동의해야 한다. */
	@PutMapping
	@ApiErrorCodes(ErrorCode.MARKETING_CONSENT_REQUIRED)
	public ApiResponse<NotificationSettingResponse> update(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody NotificationSettingRequest request) {
		return ApiResponse.ok(notificationSettingService.update(CurrentMember.id(jwt), request));
	}
}
