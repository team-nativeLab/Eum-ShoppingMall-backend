package com.example.shopping.domain.benefit.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.benefit.dto.request.AdminCouponIssueRequest;
import com.example.shopping.domain.benefit.dto.request.AdminCouponRequest;
import com.example.shopping.domain.benefit.dto.response.AdminCouponIssueResponse;
import com.example.shopping.domain.benefit.dto.response.AdminCouponResponse;
import com.example.shopping.domain.benefit.service.AdminCouponService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 쿠폰 관리(#256). 모든 상품에 쓰는 쿠폰이고 주문 한 건에 한 장만 쓴다. 상태(진행·예정·중지·종료)는 기간과 중지 여부로 서버가 계산한다.
 */
@Tag(name = "쿠폰 관리")
@RestController
@RequestMapping("/api/v1/admin/coupons")
@RequiredArgsConstructor
public class AdminCouponController {

	private final AdminCouponService adminCouponService;

	/** 쿠폰 목록. 최근 등록한 것부터 */
	@GetMapping
	public ApiResponse<PageResponse<AdminCouponResponse>> coupons(@PageableDefault(size = 20) Pageable pageable) {
		return ApiResponse.ok(adminCouponService.list(pageable));
	}

	/**
	 * 쿠폰 등록. 코드가 겹치면 409(COUPON_CODE_DUPLICATED), 종료일이 시작일보다 앞서면 400(COUPON_INVALID_PERIOD),
	 * 정률 할인이 100%를 넘으면 400(COUPON_INVALID_RATE), 발급일 기준인데 유효기간(일)이 없으면 400(COUPON_VALIDITY_DAYS_REQUIRED)
	 */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<AdminCouponResponse> create(@Valid @RequestBody AdminCouponRequest request) {
		return ApiResponse.ok(adminCouponService.create(request));
	}

	/**
	 * 쿠폰 전체 수정. 할인 값·최소 주문 금액·중지(paused)는 이미 받은 쿠폰에도 적용되고, 이미 받은 쿠폰의 유효기간은 그대로다.
	 *
	 * @param couponId 쿠폰 ID
	 */
	@PutMapping("/{couponId}")
	public ApiResponse<AdminCouponResponse> update(@PathVariable Long couponId,
			@Valid @RequestBody AdminCouponRequest request) {
		return ApiResponse.ok(adminCouponService.update(couponId, request));
	}

	/**
	 * 고른 회원에게 쿠폰 발급(#283). 받는 방법과 상관없이 발급할 수 있고(ADMIN 쿠폰은 이 방법으로만 받는다), 진행 중이 아니거나
	 * 발급 수량이 이미 다 찼으면 409(COUPON_NOT_ISSUABLE). 이미 받았거나 정지·탈퇴했거나 회원 유형이 맞지 않는 회원, 발급 수량이 다 찬 뒤의 회원은 건너뛰고
	 * 응답의 skipped에 까닭을 적는다.
	 *
	 * @param couponId 쿠폰 ID
	 */
	@PostMapping("/{couponId}/issues")
	@ApiErrorCodes({ ErrorCode.COUPON_NOT_FOUND, ErrorCode.COUPON_NOT_ISSUABLE })
	public ApiResponse<AdminCouponIssueResponse> issue(@PathVariable Long couponId,
			@Valid @RequestBody AdminCouponIssueRequest request) {
		return ApiResponse.ok(adminCouponService.issue(couponId, request));
	}

	/**
	 * 쿠폰 삭제. 한 장도 발급하지 않은 쿠폰만 지운다. 발급한 쿠폰은 409(COUPON_IN_USE)이니 중지(paused)로 바꾼다.
	 *
	 * @param couponId 쿠폰 ID
	 */
	@DeleteMapping("/{couponId}")
	public ApiResponse<Void> delete(@PathVariable Long couponId) {
		adminCouponService.delete(couponId);
		return ApiResponse.ok(null);
	}
}
