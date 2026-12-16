package com.example.shopping.domain.notification.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.notification.dto.response.MemberNotificationResponse;
import com.example.shopping.domain.notification.dto.response.UnreadCountResponse;
import com.example.shopping.domain.notification.service.MemberNotificationService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/**
 * 알림함. 주문 발송·배송 완료, 취소·반품·교환 완료·거절, 1:1 문의 답변을 남긴다. 알림은 90일 보관한다.
 * 앱 푸시 수신 설정과 관계없이 알림함에는 늘 남는다.
 */
@Tag(name = "알림")
@RestController
@RequestMapping("/api/v1/me/notifications")
@RequiredArgsConstructor
public class MemberNotificationController {

	private final MemberNotificationService memberNotificationService;

	/** 내 알림 목록. 최근 알림부터, page(0부터)·size(기본 20)로 나눈다. */
	@GetMapping
	public ApiResponse<PageResponse<MemberNotificationResponse>> list(@AuthenticationPrincipal Jwt jwt,
			@PageableDefault(size = 20) Pageable pageable) {
		return ApiResponse.ok(memberNotificationService.list(CurrentMember.id(jwt), pageable));
	}

	/** 읽지 않은 알림 수(종 아이콘 배지) */
	@GetMapping("/unread-count")
	public ApiResponse<UnreadCountResponse> unreadCount(@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(memberNotificationService.unreadCount(CurrentMember.id(jwt)));
	}

	/**
	 * 읽음 처리. 이미 읽은 알림이어도 200이다.
	 *
	 * @param notificationId 알림 ID
	 */
	@PatchMapping("/{notificationId}/read")
	@ApiErrorCodes(ErrorCode.NOTIFICATION_NOT_FOUND)
	public ApiResponse<Void> markRead(@AuthenticationPrincipal Jwt jwt, @PathVariable Long notificationId) {
		memberNotificationService.markRead(CurrentMember.id(jwt), notificationId);
		return ApiResponse.ok(null);
	}

	/** 모두 읽음 처리 */
	@PatchMapping("/read-all")
	public ApiResponse<Void> markAllRead(@AuthenticationPrincipal Jwt jwt) {
		memberNotificationService.markAllRead(CurrentMember.id(jwt));
		return ApiResponse.ok(null);
	}
}
