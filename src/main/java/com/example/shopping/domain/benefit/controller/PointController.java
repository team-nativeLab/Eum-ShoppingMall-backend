package com.example.shopping.domain.benefit.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.benefit.dto.response.MyPointsResponse;
import com.example.shopping.domain.benefit.service.PointService;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 내 적립금(#256). 주문(POST /api/v1/orders)의 pointsToUse로 쓴다. 구매 적립과 자동 소멸은 아직 없다. */
@Tag(name = "적립금")
@RestController
@RequestMapping("/api/v1/me/points")
@RequiredArgsConstructor
public class PointController {

	private final PointService pointService;

	/** 잔액과 증감 내역(최근 것부터) */
	@GetMapping
	public ApiResponse<MyPointsResponse> myPoints(@AuthenticationPrincipal Jwt jwt,
			@PageableDefault(size = 20) Pageable pageable) {
		return ApiResponse.ok(pointService.myPoints(CurrentMember.id(jwt), pageable));
	}
}
