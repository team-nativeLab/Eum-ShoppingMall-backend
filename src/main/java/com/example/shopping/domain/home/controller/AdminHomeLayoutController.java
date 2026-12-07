package com.example.shopping.domain.home.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.home.dto.HomeLayout;
import com.example.shopping.domain.home.service.AdminHomeLayoutService;
import com.example.shopping.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 관리자 홈 화면 편성(히어로, 프로모션, 서비스 안내, 베스트 상품, 견적 문의 띠). 화면 단위로 통째로 저장한다. */
@Tag(name = "홈 편성 관리")
@RestController
@RequestMapping("/api/v1/admin/home")
@RequiredArgsConstructor
public class AdminHomeLayoutController {

	private final AdminHomeLayoutService adminHomeLayoutService;

	/** 저장한 홈 편성. 저장한 적이 없으면 빈 목록과 null(견적 문의 띠) */
	@GetMapping
	public ApiResponse<HomeLayout> get() {
		return ApiResponse.ok(adminHomeLayoutService.get());
	}

	/** 홈 편성 전체를 바꾼다. 저장 즉시 고객 홈에 반영된다. */
	@PutMapping
	@io.swagger.v3.oas.annotations.Operation(summary = "홈 편성 저장", description = """
				홈 편성 전체를 교체합니다. 프로모션 문구만 바꿀 때도 먼저 `GET /api/v1/admin/home`으로 현재 편성을 읽고,
				응답의 나머지 필드는 유지한 채 `promoBanners`의 `title`과 `description`만 수정해 전체 본문을 보내세요.
				프로모션 카드는 각 항목의 `id`로 식별하므로 문구 수정 때 기존 ID를 유지하세요.
				`title`은 표시할 줄마다 문자열 배열 항목 하나를 쓰고, `description`은 줄바꿈을 `\\n`으로 표현하는 문자열입니다.

				프로모션 한 카드 문구 예: `{"title":["현장을 위한","맞춤 안전 솔루션"],"description":"공간과 환경에 맞는\\n최적의 솔루션을 제안합니다."}`
				""")
	public ApiResponse<HomeLayout> save(@Valid @RequestBody HomeLayout layout) {
		return ApiResponse.ok(adminHomeLayoutService.save(layout));
	}
}
