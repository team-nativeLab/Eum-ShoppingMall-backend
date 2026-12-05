package com.example.shopping.domain.order.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.order.dto.response.RemoteAreaFeeResponse;
import com.example.shopping.domain.order.dto.response.ShippingPolicyResponse;
import com.example.shopping.domain.order.service.ShippingPolicyService;
import com.example.shopping.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 상품·장바구니 화면의 배송비 안내(예: 10만 원 이상 무료배송)에 쓴다. 로그인 없이 조회한다. */
@Tag(name = "배송비 정책")
@RestController
@RequiredArgsConstructor
public class ShippingPolicyController {

	private final ShippingPolicyService shippingPolicyService;

	/** 쇼핑몰 안내용 배송비 정책(기본 배송비, 무료배송 기준, 제주·도서산간 추가 배송비, 반품·교환 배송비) */
	@GetMapping("/api/v1/shipping-policy")
	public ApiResponse<ShippingPolicyResponse> get() {
		return ApiResponse.ok(shippingPolicyService.get());
	}

	/**
	 * 배송지 우편번호의 제주·도서산간 추가 배송비(#254). 주문서에서 배송지를 고르면 불러 배송비에 더해 보여 준다.
	 * 주문할 때 서버가 같은 규칙으로 다시 계산한다(주문 응답의 remoteAreaFee). 다섯 자리 숫자가 아니면 400(INVALID_INPUT)
	 *
	 * @param zipCode 배송지 우편번호(다섯 자리)
	 */
	@GetMapping("/api/v1/shipping-policy/remote-area")
	public ApiResponse<RemoteAreaFeeResponse> remoteAreaFee(@RequestParam String zipCode) {
		return ApiResponse.ok(shippingPolicyService.remoteAreaFee(zipCode));
	}
}
