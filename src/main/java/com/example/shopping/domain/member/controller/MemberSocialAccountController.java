package com.example.shopping.domain.member.controller;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.member.dto.request.SocialLinkRequest;
import com.example.shopping.domain.member.dto.response.SocialAccountResponse;
import com.example.shopping.domain.member.entity.SocialProvider;
import com.example.shopping.domain.member.service.SocialAuthService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 내 계정에 연결한 카카오·구글 계정 보기(#225)·연결하기(#260)·연결 끊기(#225) */
@Tag(name = "내 정보")
@RestController
@RequestMapping("/api/v1/me/social-accounts")
@RequiredArgsConstructor
public class MemberSocialAccountController {

	private final SocialAuthService socialAuthService;

	/** 연결한 카카오·구글 계정. 연결한 순서대로 */
	@GetMapping
	public ApiResponse<List<SocialAccountResponse>> accounts(@AuthenticationPrincipal Jwt jwt) {
		return ApiResponse.ok(socialAuthService.accounts(CurrentMember.id(jwt)));
	}

	/**
	 * 카카오(kakao)·구글(google) 계정 연결(#260). 이메일이 달라도 연결하고, 연결한 뒤에는 그 계정으로 바로 로그인한다.
	 * 웹은 카카오·구글 로그인 화면에서 돌아올 때 받은 code와 redirectUri, PKCE의 codeVerifier를 보내고(셋 다 필요),
	 * 앱은 SDK가 받은 token만 보낸다. 응답은 연결한 뒤의 연결 목록이다. 같은 계정을 다시 연결하면 그대로 성공한다.
	 * 400: 웹·앱 값을 섞거나 빠뜨림(SOCIAL_LINK_REQUEST_INVALID), 등록하지 않은 돌아올 주소(SOCIAL_REDIRECT_URI_NOT_ALLOWED),
	 * 카카오·구글이 확인해 주지 않음(SOCIAL_LINK_FAILED). 403: 관리자 계정. 409: 다른 회원에 연결된 계정
	 * (SOCIAL_ACCOUNT_IN_USE), 같은 제공자의 다른 계정을 이미 연결함(SOCIAL_ALREADY_LINKED, 먼저 연결을 끊는다).
	 *
	 * @param provider 연결할 계정. kakao 또는 google(대소문자 무관)
	 */
	@PostMapping("/{provider}")
	@ApiErrorCodes({ ErrorCode.SOCIAL_PROVIDER_NOT_SUPPORTED, ErrorCode.SOCIAL_LINK_REQUEST_INVALID,
			ErrorCode.SOCIAL_REDIRECT_URI_NOT_ALLOWED, ErrorCode.SOCIAL_LINK_FAILED, ErrorCode.FORBIDDEN,
			ErrorCode.SOCIAL_ACCOUNT_IN_USE, ErrorCode.SOCIAL_ALREADY_LINKED, ErrorCode.SOCIAL_LOGIN_NOT_CONFIGURED,
			ErrorCode.SOCIAL_PROVIDER_UNAVAILABLE })
	public ApiResponse<List<SocialAccountResponse>> link(@AuthenticationPrincipal Jwt jwt,
			@PathVariable String provider, @Valid @RequestBody SocialLinkRequest request,
			HttpServletRequest httpRequest) {
		return ApiResponse.ok(socialAuthService.link(CurrentMember.id(jwt), SocialProvider.fromPath(provider),
				request, httpRequest.getRemoteAddr()));
	}

	/**
	 * 카카오(kakao)·구글(google) 연결 끊기. 비밀번호가 없는 계정의 마지막 연결이면 로그인할 방법이 없어지므로 409
	 * (SOCIAL_UNLINK_NOT_ALLOWED). 연결하지 않은 제공자면 404(SOCIAL_ACCOUNT_NOT_LINKED)
	 *
	 * @param provider 연결을 끊을 계정. kakao 또는 google(대소문자 무관)
	 */
	@DeleteMapping("/{provider}")
	@ApiErrorCodes({ ErrorCode.SOCIAL_PROVIDER_NOT_SUPPORTED, ErrorCode.SOCIAL_ACCOUNT_NOT_LINKED,
			ErrorCode.SOCIAL_UNLINK_NOT_ALLOWED })
	public ApiResponse<Void> unlink(@AuthenticationPrincipal Jwt jwt, @PathVariable String provider) {
		socialAuthService.unlink(CurrentMember.id(jwt), SocialProvider.fromPath(provider));
		return ApiResponse.ok(null);
	}
}
