package com.example.shopping.domain.member.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.consent.dto.request.MarketingConsentRequest;
import com.example.shopping.domain.consent.dto.response.MarketingConsentResponse;
import com.example.shopping.domain.member.dto.request.AccountWithdrawalRequest;
import com.example.shopping.domain.member.dto.response.MeResponse;
import com.example.shopping.domain.member.dto.request.PasswordChangeRequest;
import com.example.shopping.domain.member.dto.request.ProfileUpdateRequest;
import com.example.shopping.domain.member.dto.response.WithdrawalCheckResponse;
import com.example.shopping.domain.member.service.MemberService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 내 정보 조회·수정, 마케팅 정보 수신 동의, 비밀번호 변경, 회원 탈퇴(탈퇴 전 확인 포함) */
@Tag(name = "내 정보")
@RestController
@RequestMapping("/api/v1/me")
@RequiredArgsConstructor
public class MemberController {

	private final MemberService memberService;

	/** WEB-020 마이페이지 조회 */
	@GetMapping
	public ApiResponse<MeResponse> me(@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(memberService.getMe(CurrentMember.id(jwt)));
	}

	/**
	 * WEB-020 내 정보 수정. 이름(name)만 받는다. 연락처(phone)를 보내면 400(PROFILE_PHONE_NOT_EDITABLE)이고 아무것도 바꾸지 않는다.
	 * 본인인증·연락처 변경 API는 없다.
	 */
	@PatchMapping
	@ApiErrorCodes({ ErrorCode.PROFILE_PHONE_NOT_EDITABLE, ErrorCode.INVALID_INPUT })
	public ApiResponse<MeResponse> updateProfile(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody ProfileUpdateRequest request) {
		return ApiResponse.ok(memberService.updateProfile(CurrentMember.id(jwt), request));
	}

	/**
	 * 마케팅 정보 수신 동의·철회(#229). 가입할 때 고른 값을 언제든 바꿀 수 있다.
	 * 바꿀 때마다 동의 기록을 새로 남기고(기존 기록은 고치지 않음), 지금 상태와 같으면 기록하지 않고 그대로 돌려준다.
	 * 응답의 changedAt으로 처리 결과(동의·철회한 날짜)를 안내한다.
	 */
	@PutMapping("/marketing-consent")
	public ApiResponse<MarketingConsentResponse> changeMarketingConsent(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody MarketingConsentRequest request) {
		return ApiResponse.ok(memberService.changeMarketingConsent(CurrentMember.id(jwt), request.agreed()));
	}

	/** WEB-020 비밀번호 변경. 현재 비밀번호를 확인한 뒤 바꾸고, 다른 기기의 로그인을 모두 끊는다. */
	@PatchMapping("/password")
	@ApiErrorCodes({ ErrorCode.PASSWORD_NOT_SET, ErrorCode.CURRENT_PASSWORD_MISMATCH, ErrorCode.PASSWORD_NOT_CHANGED })
	public ApiResponse<Void> changePassword(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody PasswordChangeRequest request) {
		memberService.changePassword(CurrentMember.id(jwt), request);
		return ApiResponse.ok(null);
	}

	/**
	 * 탈퇴하기 전 확인(#234). 탈퇴할 수 있는지, 막는 주문이 몇 건인지, 비밀번호를 물어야 하는지 알려 준다.
	 * 탈퇴 화면은 이 값으로 안내하고, 최종 판단은 탈퇴 요청(409 ACCOUNT_HAS_ACTIVE_ORDERS)에서 다시 한다.
	 */
	@GetMapping("/withdrawal-check")
	public ApiResponse<WithdrawalCheckResponse> withdrawalCheck(@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(memberService.withdrawalCheck(CurrentMember.id(jwt)));
	}

	/**
	 * 회원 탈퇴. 비밀번호가 있는 계정은 현재 비밀번호를 확인해 password가 없거나 틀리면 400(CURRENT_PASSWORD_MISMATCH)이다.
	 * 비밀번호가 없는 계정(카카오·구글로만 가입)은 확인하지 않는다. 탈퇴 사유(reason, reasonDetail)는 선택이고 관리자 회원 상세에 남는다(#234).
	 * 결제·배송·취소가 끝나지 않은 주문이 있으면 409(ACCOUNT_HAS_ACTIVE_ORDERS). 탈퇴하면 이메일·이름·연락처를 지우고(주문 기록은 남김)
	 * 장바구니·배송지·카카오·구글 연결을 지우며 모든 기기에서 로그아웃된다. 같은 이메일로 다시 가입할 수 있다.
	 */
	@DeleteMapping
	@ApiErrorCodes({ ErrorCode.CURRENT_PASSWORD_MISMATCH, ErrorCode.ACCOUNT_HAS_ACTIVE_ORDERS })
	public ApiResponse<Void> withdraw(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody AccountWithdrawalRequest request) {
		memberService.withdraw(CurrentMember.id(jwt), request.password(), request.reason(), request.reasonDetail());
		return ApiResponse.ok(null);
	}
}
