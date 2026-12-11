package com.example.shopping.domain.benefit.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.benefit.dto.response.BenefitPolicyResponse;
import com.example.shopping.domain.benefit.service.BenefitPolicyService;
import com.example.shopping.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 할인 안내(#283). 로그인 없이 조회한다. */
@Tag(name = "할인 안내")
@RestController
@RequiredArgsConstructor
public class BenefitPolicyController {

	private final BenefitPolicyService benefitPolicyService;

	/**
	 * 사업자 회원 할인·첫 구매 할인과 쿠폰 사용 규칙. 할인 안내 화면과 주문서 안내에 쓴다. 실제 할인 금액은 주문서 미리 계산
	 * (POST /api/v1/orders/preview)이 정한다.
	 */
	@GetMapping("/api/v1/discount-policy")
	public ApiResponse<BenefitPolicyResponse> get() {
		return ApiResponse.ok(benefitPolicyService.getBenefitPolicy());
	}
}
