package com.example.shopping.domain.member.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;

import com.example.shopping.global.security.AccessTokenStateStore;
import com.example.shopping.global.security.AccessTokenValidator;
import com.example.shopping.global.security.JwtTokenProvider;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AccessTokenService {

	private static final long CLOCK_SKEW_SECONDS = 60;

	private final JwtDecoder jwtDecoder;
	private final AccessTokenStateStore stateStore;
	private final JwtTokenProvider jwtTokenProvider;

	/**
	 * 유효한 Access 토큰을 폐기한다. 만료되었거나 엉터리인 토큰은 폐기할 필요가 없다.
	 *
	 * @return 그 토큰의 로그인 세션 ID(#298). 폐기하지 않았거나 세션 ID가 없는 이전 토큰이면 비어 있다.
	 */
	public Optional<String> revokeIfValid(String authorizationHeader) {
		if (authorizationHeader == null || !authorizationHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
			return Optional.empty();
		}
		String token = authorizationHeader.substring("Bearer ".length()).trim();
		if (token.isEmpty()) {
			return Optional.empty();
		}
		try {
			Jwt jwt = jwtDecoder.decode(token);
			if (jwt.getId() == null || jwt.getExpiresAt() == null) {
				return Optional.empty();
			}
			Duration ttl = Duration.between(Instant.now(), jwt.getExpiresAt()).plusSeconds(CLOCK_SKEW_SECONDS);
			stateStore.revoke(jwt.getId(), ttl);
			return Optional.ofNullable(jwt.getClaimAsString(JwtTokenProvider.SESSION_CLAIM));
		} catch (JwtException ignored) {
			// Logout must still revoke the refresh cookie when the access token has expired or is malformed.
			return Optional.empty();
		}
	}

	/**
	 * 로그인 세션 하나의 Access 토큰을 모두 거절한다(#298). 클라이언트가 받지 못한 Access 토큰까지 막도록 가장 늦게 발급된
	 * 토큰이 끝날 때까지(Access 토큰 수명) 남긴다.
	 */
	public void revokeSession(String sessionId) {
		stateStore.revoke(AccessTokenValidator.sessionKey(sessionId),
				Duration.ofSeconds(jwtTokenProvider.accessTokenExpiry() + CLOCK_SKEW_SECONDS));
	}
}
