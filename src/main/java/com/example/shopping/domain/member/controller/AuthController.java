package com.example.shopping.domain.member.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.member.controller.AuthTokenResponder.Session;
import com.example.shopping.domain.member.dto.AuthTokens;
import com.example.shopping.domain.member.dto.request.EmailVerificationConfirmRequest;
import com.example.shopping.domain.member.dto.request.EmailVerificationSendRequest;
import com.example.shopping.domain.member.dto.request.FindEmailRequest;
import com.example.shopping.domain.member.dto.request.LoginRequest;
import com.example.shopping.domain.member.dto.request.PasswordResetConfirmRequest;
import com.example.shopping.domain.member.dto.response.EmailVerificationConfirmResponse;
import com.example.shopping.domain.member.dto.response.EmailVerificationSendResponse;
import com.example.shopping.domain.member.dto.response.LoginResponse;
import com.example.shopping.domain.member.dto.request.SignupRequest;
import com.example.shopping.domain.member.dto.response.SignupResponse;
import com.example.shopping.domain.member.dto.response.WebLoginResponse;
import com.example.shopping.domain.member.service.AdminMfaService;
import com.example.shopping.domain.member.service.AuthService.WebLoginResult;
import com.example.shopping.domain.member.service.AuthService;
import com.example.shopping.domain.member.service.EmailVerificationService;
import com.example.shopping.domain.member.service.FindEmailService;
import com.example.shopping.domain.member.service.PasswordResetService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 회원가입·이메일 인증·비밀번호 재설정·이메일 찾기와 웹 로그인. 웹 로그인·재발급·로그아웃은 Refresh 토큰을 HttpOnly 쿠키로 주고받는다. */
@Tag(name = "인증")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

	private final AuthService authService;
	private final AuthTokenResponder responder;
	private final EmailVerificationService emailVerificationService;
	private final PasswordResetService passwordResetService;
	private final FindEmailService findEmailService;

	/**
	 * 이메일(아이디) 찾기(#234). 이름과 휴대폰 번호가 맞는 회원이 있으면 가입한 휴대폰 번호로 이메일을 알림톡으로 보낸다.
	 * 계정이 있는지 드러내지 않도록 응답은 늘 같다(200). 같은 번호로는 하루 3통까지 보내고, 관리자 계정은 찾지 않는다.
	 * 알림톡 대행사·템플릿(ALIMTALK_FIND_EMAIL_TEMPLATE)을 설정하기 전에는 보내지 않는다.
	 */
	@PostMapping("/find-email")
	public ApiResponse<Void> findEmail(@Valid @RequestBody FindEmailRequest request) {
		findEmailService.sendEmails(request.name(), request.phone());
		return ApiResponse.ok(null);
	}

	/** WEB-019 회원가입 */
	@PostMapping("/signup")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<SignupResponse> signup(@Valid @RequestBody SignupRequest request) {
		return ApiResponse.ok(authService.signup(request));
	}

	/**
	 * 회원가입 이메일 인증번호를 보낸다. 이미 가입된 이메일이면 인증번호 대신 안내 메일을 보내고 응답은 같다. 1분 안에 다시 요청하면 429.
	 * 로봇 확인을 켰고 하루에 3통을 넘게 요청하면 captchaToken(action=send-code)이 필요하다(#166).
	 */
	@PostMapping("/email-verifications")
	public ApiResponse<EmailVerificationSendResponse> sendEmailVerification(
			@Valid @RequestBody EmailVerificationSendRequest request, HttpServletRequest httpRequest) {
		return ApiResponse.ok(emailVerificationService.sendSignupCode(request.email(), request.captchaToken(),
				httpRequest.getRemoteAddr()));
	}

	/**
	 * 인증번호를 확인하고 회원가입 요청에 넣을 확인 토큰을 준다.
	 * 3번 틀리면 다음부터 로봇 확인 토큰(captchaToken)이 필요하고(CAPTCHA_REQUIRED), 5번 틀리면 1시간 동안 막힌다(429).
	 */
	@PostMapping("/email-verifications/confirm")
	public ApiResponse<EmailVerificationConfirmResponse> confirmEmailVerification(
			@Valid @RequestBody EmailVerificationConfirmRequest request, HttpServletRequest httpRequest) {
		return ApiResponse.ok(emailVerificationService.confirmSignupCode(request.email(), request.code(),
				request.captchaToken(), httpRequest.getRemoteAddr()));
	}

	/**
	 * 비밀번호 재설정 인증번호를 보낸다. 가입 여부가 드러나지 않도록 가입되지 않은 이메일이어도 똑같이 성공으로 응답한다.
	 * 로봇 확인을 켰고 하루에 3통을 넘게 요청하면 captchaToken(action=send-code)이 필요하다(#166).
	 */
	@PostMapping("/password-reset")
	public ApiResponse<Void> requestPasswordReset(@Valid @RequestBody EmailVerificationSendRequest request,
			HttpServletRequest httpRequest) {
		passwordResetService.requestReset(request.email(), request.captchaToken(), httpRequest.getRemoteAddr());
		return ApiResponse.ok(null);
	}

	/** 인증번호를 확인하고 비밀번호를 바꾼다. 다른 기기의 로그인은 모두 끊긴다. 틀렸을 때의 제한은 가입 인증번호와 같다. */
	@PostMapping("/password-reset/confirm")
	public ApiResponse<Void> resetPassword(@Valid @RequestBody PasswordResetConfirmRequest request,
			HttpServletRequest httpRequest) {
		passwordResetService.resetPassword(request.email(), request.code(), request.newPassword(),
				request.captchaToken(), httpRequest.getRemoteAddr());
		return ApiResponse.ok(null);
	}

	/**
	 * WEB-018·ADM-001 웹 로그인(#252). 회원과 관리자가 함께 쓰고, 응답의 role이 ADMIN·SUPER_ADMIN이면 관리자 화면으로 보낸다.
	 * Access 토큰은 응답 본문으로 준다. Refresh 토큰은 회원이면 쿠키 refresh_token, 관리자면 관리자 쿠키 admin_refresh_token이다.
	 * 관리자 OTP는 보류 중이며, 켜면(ADMIN_MFA_REQUIRED) 관리자는 토큰 대신 mfaToken을 받는다.
	 * 로봇 확인(CAPTCHA_ENABLED)을 켰을 때만 CAPTCHA_REQUIRED·CAPTCHA_INVALID·CAPTCHA_UNAVAILABLE이 오고, 껐으면 여러 번 틀린
	 * 이메일은 10분 동안 LOGIN_LOCKED다.
	 */
	@PostMapping("/login")
	@ApiErrorCodes({ ErrorCode.CAPTCHA_REQUIRED, ErrorCode.CAPTCHA_INVALID, ErrorCode.LOGIN_FAILED,
			ErrorCode.ACCOUNT_SUSPENDED, ErrorCode.LOGIN_LOCKED, ErrorCode.CAPTCHA_UNAVAILABLE })
	public ResponseEntity<ApiResponse<WebLoginResponse>> login(@Valid @RequestBody LoginRequest request,
			HttpServletRequest httpRequest) {
		WebLoginResult result = authService.webLogin(request, httpRequest.getRemoteAddr());
		if (result.mfaChallenge() != null) {
			AdminMfaService.Challenge challenge = result.mfaChallenge();
			return ResponseEntity.ok(ApiResponse.ok(WebLoginResponse.mfa(result.role(), challenge.mfaToken(),
					challenge.expiresIn(), challenge.setupRequired())));
		}
		AuthTokens tokens = result.tokens();
		return responder.withTokens(result.adminSession() ? Session.ADMIN : Session.MEMBER, tokens,
				WebLoginResponse.authenticated(result.role(), tokens.accessToken(), tokens.expiresIn()));
	}

	/**
	 * Refresh 쿠키로 Access 토큰을 다시 발급한다. Refresh 토큰도 새것으로 교체된다. 관리자 토큰은 발급하지 않는다.
	 * 재발급은 멱등하지 않다. 응답을 못 받아 같은 Refresh 토큰을 10초 안에 다시 보내면 401이고, 10초가 지나 다시 보내면 탈취로 보고
	 * 그 계정의 모든 기기의 Refresh 토큰을 폐기한다(이미 받은 Access 토큰은 만료까지 남는다). 응답을 못 받았으면 다시 로그인한다
	 * (docs/auth-session.md).
	 *
	 * @param refreshToken Refresh 토큰 쿠키(refresh_token). 브라우저가 자동으로 붙인다.
	 */
	@PostMapping("/refresh")
	public ResponseEntity<ApiResponse<LoginResponse>> refresh(
			@CookieValue(name = AuthTokenResponder.REFRESH_COOKIE, required = false) String refreshToken) {
		return responder.withTokens(Session.MEMBER, authService.refresh(refreshToken));
	}

	/**
	 * Authorization 헤더의 Access 토큰과 Refresh 쿠키를 폐기한다. 둘 중 하나만 있어도 된다.
	 * 그 로그인 세션(로그인 한 번에서 이어진 Refresh 토큰 전체와 Access 토큰)을 끝낸다. 재발급 응답을 못 받아 예전 토큰만 가지고 있어도
	 * 그 뒤에 발급된 토큰까지 함께 끊긴다. 다른 기기의 로그인은 그대로다. 토큰이 없거나 이미 끝났어도 성공하므로 여러 번 보내도 된다
	 * (docs/auth-session.md).
	 *
	 * @param refreshToken        Refresh 토큰 쿠키(refresh_token). 브라우저가 자동으로 붙인다.
	 * @param authorizationHeader Bearer {Access 토큰}. 보내면 그 Access 토큰도 바로 폐기한다.
	 */
	@PostMapping("/logout")
	public ResponseEntity<ApiResponse<Void>> logout(
			@CookieValue(name = AuthTokenResponder.REFRESH_COOKIE, required = false) String refreshToken,
			@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorizationHeader) {
		authService.logout(refreshToken, authorizationHeader);
		return responder.withoutTokens(Session.MEMBER);
	}
}
