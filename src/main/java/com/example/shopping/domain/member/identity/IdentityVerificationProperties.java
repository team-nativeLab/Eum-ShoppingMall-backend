package com.example.shopping.domain.member.identity;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.StringUtils;

/**
 * 휴대폰 본인인증 설정(#239). 포트원(PortOne) V2 본인인증을 쓴다. 키가 없으면 본인인증 API는 503이고 나머지 기능은 그대로 동작한다.
 *
 * @param portone 포트원 연결 정보
 * @param maxAge  인증을 마친 뒤 이 시간 안에 쓴 본인인증만 받는다. 오래전에 받은 인증 ID를 다시 쓰지 못하게 한다.
 */
@ConfigurationProperties("app.identity-verification")
public record IdentityVerificationProperties(@DefaultValue Portone portone, @DefaultValue("10m") Duration maxAge) {

	/**
	 * @param apiSecret 포트원 V2 API Secret(관리자 콘솔 > 연동 정보). 서버에만 둔다.
	 * @param baseUrl   포트원 API 주소
	 */
	public record Portone(String apiSecret, @DefaultValue("https://api.portone.io") String baseUrl) {

		public boolean configured() {
			return StringUtils.hasText(apiSecret);
		}
	}
}
