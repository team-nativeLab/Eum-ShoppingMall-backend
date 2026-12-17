package com.example.shopping.domain.member.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.member.controller.AuthTokenResponder.Session;
import com.example.shopping.domain.member.dto.request.AdminMfaTokenRequest;
import com.example.shopping.domain.member.dto.request.AdminMfaVerifyRequest;
import com.example.shopping.domain.member.dto.response.AdminMfaSetupResponse;
import com.example.shopping.domain.member.dto.response.LoginResponse;
import com.example.shopping.domain.member.service.AdminMfaService;
import com.example.shopping.domain.member.service.AuthService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 관리자 세션은 회원 세션과 따로 둔다(#163). Refresh 쿠키(admin_refresh_token)는 이 경로로만 가고,
 * 재발급·로그아웃은 관리자 화면 주소(CORS_ADMIN_ORIGINS)에서 온 요청만 받는다(RefreshCookieOriginFilter).
 * 관리자도 웹 로그인(POST /api/v1/auth/login)으로 들어오고(#252), OTP 두 번째 단계(#164)는 보류 중이다(ADMIN_MFA_REQUIRED).
 * 세션은 30분 동안 쓰지 않거나 로그인한 지 8시간이 지나면 끝난다.
 */
@Tag(name = "관리자 인증")
@RestController
@RequestMapping("/api/v1/admin/auth")
@RequiredArgsConstructor
public class AdminAuthController {

	private final AuthService authService;
	private final AdminMfaService adminMfaService;
	private final AuthTokenResponder responder;

	/** OTP 앱에 등록할 비밀 키와 QR 주소. OTP를 아직 등록하지 않은 관리자만 받는다(이미 등록했으면 409). */
	@PostMapping("/mfa/setup")
	@ApiErrorCodes({ ErrorCode.ADMIN_MFA_TOKEN_INVALID, ErrorCode.ADMIN_MFA_ALREADY_ENABLED })
	public ApiResponse<AdminMfaSetupResponse> setupMfa(@Valid @RequestBody AdminMfaTokenRequest request) {
		return ApiResponse.ok(adminMfaService.setup(request.mfaToken()));
	}

	/** 관리자 로그인 2단계(OTP). 코드를 확인하고 토큰을 준다. 처음 넣은 코드면 OTP 등록도 이때 끝난다. */
	@PostMapping("/mfa/verify")
	@ApiErrorCodes({ ErrorCode.ADMIN_MFA_SETUP_REQUIRED, ErrorCode.ADMIN_MFA_TOKEN_INVALID,
			ErrorCode.ADMIN_MFA_CODE_INVALID, ErrorCode.ADMIN_MFA_LOCKED })
	public ResponseEntity<ApiResponse<LoginResponse>> verifyMfa(@Valid @RequestBody AdminMfaVerifyRequest request,
			HttpServletRequest httpRequest) {
		return responder.withTokens(Session.ADMIN,
				authService.verifyAdminMfa(request.mfaToken(), request.code(), httpRequest.getRemoteAddr()));
	}

	/**
	 * 관리자 Refresh 쿠키로 Access 토큰을 다시 발급한다. Refresh 토큰도 새것으로 교체된다.
	 * 응답에는 토큰만 있다. 화면을 새로 고친 뒤 관리자 정보는 GET /api/v1/admin/me로 복원한다(#248).
	 * 쿠키가 없거나 만료·폐기·재사용됐거나 30분 미사용·8시간이 지났거나, 계정이 정지되거나 권한·비밀번호가 바뀌었으면
	 * 401(UNAUTHORIZED)이니 다시 로그인한다. 관리자 화면 주소(CORS_ADMIN_ORIGINS)가 아닌 Origin에서 보내면 403(FORBIDDEN)이다.
	 * 재발급은 멱등하지 않다. 응답을 못 받아 같은 Refresh 토큰을 10초 안에 다시 보내면 401이고, 10초가 지나 다시 보내면 탈취로 보고
	 * 그 계정의 모든 기기의 Refresh 토큰을 폐기한다(이미 받은 Access 토큰은 만료까지 남는다). 응답을 못 받았으면 다시 로그인한다
	 * (docs/auth-session.md).
	 *
	 * @param refreshToken 관리자 Refresh 토큰 쿠키(admin_refresh_token). 브라우저가 자동으로 붙인다.
	 */
	@PostMapping("/refresh")
	@ApiErrorCodes({ ErrorCode.UNAUTHORIZED, ErrorCode.FORBIDDEN })
	public ResponseEntity<ApiResponse<LoginResponse>> refresh(
			@CookieValue(name = AuthTokenResponder.ADMIN_REFRESH_COOKIE, required = false) String refreshToken) {
		return responder.withTokens(Session.ADMIN, authService.adminRefresh(refreshToken));
	}

	/**
	 * Authorization 헤더의 Access 토큰과 관리자 Refresh 쿠키를 폐기한다. 쿠키·토큰이 없거나 이미 끝났어도 성공한다.
	 * 그 로그인 세션(로그인 한 번에서 이어진 Refresh 토큰 전체와 Access 토큰)을 끝낸다. 재발급 응답을 못 받아 예전 토큰만 가지고 있어도
	 * 그 뒤에 발급된 토큰까지 함께 끊긴다. 다른 기기의 로그인은 그대로다. 토큰이 없거나 이미 끝났어도 성공하므로 여러 번 보내도 된다
	 * (docs/auth-session.md).
	 * 관리자 화면 주소(CORS_ADMIN_ORIGINS)가 아닌 Origin에서 보내면 403(FORBIDDEN)이다.
	 *
	 * @param refreshToken        관리자 Refresh 토큰 쿠키(admin_refresh_token). 브라우저가 자동으로 붙인다.
	 * @param authorizationHeader Bearer {Access 토큰}. 보내면 그 Access 토큰도 바로 폐기한다.
	 */
	@PostMapping("/logout")
	@ApiErrorCodes(ErrorCode.FORBIDDEN)
	public ResponseEntity<ApiResponse<Void>> logout(
			@CookieValue(name = AuthTokenResponder.ADMIN_REFRESH_COOKIE, required = false) String refreshToken,
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorizationHeader) {
		authService.logout(refreshToken, authorizationHeader);
		return responder.withoutTokens(Session.ADMIN);
	}
}
