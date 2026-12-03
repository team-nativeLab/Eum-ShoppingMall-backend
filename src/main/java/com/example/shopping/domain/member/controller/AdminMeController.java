package com.example.shopping.domain.member.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.member.dto.response.AdminMeResponse;
import com.example.shopping.domain.member.service.MemberService;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 관리자 화면 세션 복원(#248) */
@Tag(name = "관리자 인증")
@RestController
@RequiredArgsConstructor
public class AdminMeController {

	private final MemberService memberService;

	/**
	 * 지금 로그인한 관리자. 화면을 새로 고치면 재발급(POST /api/v1/admin/auth/refresh)으로 Access 토큰을 받은 뒤
	 * 이 API로 관리자 정보(ID·이메일·이름·역할·상태)를 복원한다.
	 */
	@GetMapping("/api/v1/admin/me")
	public ApiResponse<AdminMeResponse> me(@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(memberService.getAdminMe(CurrentMember.id(jwt)));
	}
}
