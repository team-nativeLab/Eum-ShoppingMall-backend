package com.example.shopping.domain.benefit.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.benefit.dto.request.AdminPointRequest;
import com.example.shopping.domain.benefit.dto.response.AdminPointResponse;
import com.example.shopping.domain.benefit.service.PointService;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 적립금 관리(#256). 회원의 지금 잔액은 회원 상세(GET /api/v1/admin/users/{userId})의 pointBalance로 본다. */
@Tag(name = "적립금 관리")
@RestController
@RequestMapping("/api/v1/admin/points")
@RequiredArgsConstructor
public class AdminPointController {

	private final PointService pointService;

	/**
	 * 적립금 내역. 최근 것부터
	 *
	 * @param memberId 이 회원의 내역만. 없으면 모든 회원
	 */
	@GetMapping
	public ApiResponse<PageResponse<AdminPointResponse>> history(@RequestParam(required = false) Long memberId,
			@PageableDefault(size = 20) Pageable pageable) {
		return ApiResponse.ok(pointService.adminHistory(memberId, pageable));
	}

	/**
	 * 적립금 지급(양수)·차감(음수). 잔액보다 많이 빼면 409(POINTS_INSUFFICIENT), 0원이면 400(POINTS_ZERO_AMOUNT),
	 * 없거나 탈퇴한 회원이면 404(MEMBER_NOT_FOUND)
	 */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<AdminPointResponse> adjust(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody AdminPointRequest request) {
		return ApiResponse.ok(pointService.adjust(CurrentMember.id(jwt), request));
	}
}
