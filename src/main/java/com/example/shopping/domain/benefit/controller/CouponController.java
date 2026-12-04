package com.example.shopping.domain.benefit.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.benefit.dto.request.CouponRedeemRequest;
import com.example.shopping.domain.benefit.dto.response.CouponOfferResponse;
import com.example.shopping.domain.benefit.dto.response.MyCouponResponse;
import com.example.shopping.domain.benefit.entity.MemberCouponStatus;
import com.example.shopping.domain.benefit.service.CouponService;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 내 쿠폰(#256). 받은 쿠폰을 주문(POST /api/v1/orders)의 memberCouponId로 보내 쓴다. 주문 한 건에 한 장만 쓴다.
 * 자동 발급 쿠폰은 내 쿠폰이나 받을 수 있는 쿠폰을 열 때 발급된다.
 */
@Tag(name = "쿠폰")
@RestController
@RequestMapping("/api/v1/me/coupons")
@RequiredArgsConstructor
public class CouponController {

	private final CouponService couponService;

	/**
	 * 받은 쿠폰. 최근에 받은 것부터. 주문서의 쿠폰 선택지는 status=AVAILABLE로 받는다(최소 주문 금액은 화면에서 비교하고 서버도 다시 확인한다).
	 *
	 * @param status AVAILABLE(지금 쓸 수 있음), PAUSED(중지됨), USED(사용), EXPIRED(기간 지남). 없으면 모두
	 */
	@GetMapping
	public ApiResponse<List<MyCouponResponse>> myCoupons(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(required = false) MemberCouponStatus status) {
		return ApiResponse.ok(couponService.myCoupons(CurrentMember.id(jwt), status));
	}

	/** 받을 수 있는 쿠폰. 지금 진행 중인 쿠폰 중 아직 남았거나 이미 받은 것(acquired). 쿠폰 코드는 보이지 않는다. */
	@GetMapping("/offers")
	public ApiResponse<List<CouponOfferResponse>> offers(@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(couponService.offers(CurrentMember.id(jwt)));
	}

	/**
	 * 쿠폰 받기(받는 방법이 DOWNLOAD인 쿠폰). 이미 받았으면 409(COUPON_ALREADY_ISSUED), 기간이 아니거나 다 발급됐으면
	 * 409(COUPON_NOT_ISSUABLE), 받기 쿠폰이 아니면 404(COUPON_NOT_FOUND)
	 *
	 * @param couponId 쿠폰 ID(받을 수 있는 쿠폰의 id)
	 */
	@PostMapping("/{couponId}/download")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<MyCouponResponse> download(@AuthenticationPrincipal Jwt jwt, @PathVariable Long couponId) {
		return ApiResponse.ok(couponService.download(CurrentMember.id(jwt), couponId));
	}

	/**
	 * 쿠폰 코드 등록(받는 방법이 CODE인 쿠폰). 없는 코드면 404(COUPON_CODE_NOT_FOUND), 이미 등록했으면 409(COUPON_ALREADY_ISSUED),
	 * 기간이 아니거나 다 발급됐으면 409(COUPON_NOT_ISSUABLE). 코드 대입을 막으려고 요청 수를 제한한다.
	 */
	@PostMapping("/redeem")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<MyCouponResponse> redeem(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody CouponRedeemRequest request) {
		return ApiResponse.ok(couponService.redeem(CurrentMember.id(jwt), request.code()));
	}
}
