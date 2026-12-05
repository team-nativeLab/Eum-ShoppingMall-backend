package com.example.shopping.domain.member.dto.request;

import jakarta.validation.constraints.Size;

/**
 * 로그인한 회원의 카카오·구글 계정 연결(#260). 웹은 code·redirectUri·codeVerifier를, 앱은 token만 보낸다.
 *
 * @param code         웹: 카카오·구글 로그인 화면에서 돌아올 때 받은 인가 코드(한 번만 쓸 수 있다)
 * @param redirectUri  웹: 인가를 요청할 때 쓴 돌아올 주소. 서버에 등록한 주소(SOCIAL_REDIRECT_URIS) 중 하나여야 한다.
 * @param codeVerifier 웹: 인가 요청의 code_challenge를 만든 원래 값(PKCE). 연결에는 꼭 보내야 한다.
 * @param token        앱: 카카오는 카카오 SDK가 준 액세스 토큰, 구글은 Google Sign-In이 준 ID 토큰
 */
public record SocialLinkRequest(
		@Size(max = 2048, message = "인가 코드가 너무 깁니다.")
		String code,

		@Size(max = 500, message = "돌아올 주소가 너무 깁니다.")
		String redirectUri,

		@Size(max = 200, message = "code_verifier가 너무 깁니다.")
		String codeVerifier,

		@Size(max = 4096, message = "토큰이 너무 깁니다.")
		String token) {

	/** 인가 코드·code_verifier·토큰 원문은 로그에 남기지 않는다. */
	@Override
	public String toString() {
		return "SocialLinkRequest[code=" + mask(code) + ", redirectUri=" + redirectUri + ", codeVerifier="
				+ mask(codeVerifier) + ", token=" + mask(token) + "]";
	}

	private static String mask(String value) {
		return value == null ? null : "****";
	}
}
