package com.example.shopping.domain.member.dto.response;

import java.time.LocalDateTime;
import java.util.List;

import com.example.shopping.domain.member.entity.SocialProvider;

/**
 * 휴대폰 본인인증으로 찾은 계정(#239). 본인인증한 이름·휴대폰 번호로 가입한 계정이다. 없으면 빈 목록이다.
 *
 * @param accounts 찾은 계정(가입한 순서대로, 5개까지)
 */
public record FindEmailIdentityResponse(List<Account> accounts) {

	/**
	 * 찾은 계정 하나
	 *
	 * @param email           로그인 이메일
	 * @param joinedAt        가입 시각
	 * @param hasPassword     비밀번호가 있는지. false면 카카오·구글로만 로그인한다.
	 * @param socialProviders 연결된 카카오·구글 계정(KAKAO, GOOGLE). 없으면 빈 목록
	 */
	public record Account(String email, LocalDateTime joinedAt, boolean hasPassword,
			List<SocialProvider> socialProviders) {
	}
}
