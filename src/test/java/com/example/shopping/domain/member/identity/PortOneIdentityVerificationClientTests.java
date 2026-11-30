package com.example.shopping.domain.member.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

/** 포트원 V2 본인인증 조회(#239). 정해 둔 포트원 응답으로 상태·시각·오류를 확인한다. */
class PortOneIdentityVerificationClientTests {

	private static final String BASE_URL = "https://api.portone.io";
	private static final Instant NOW = Instant.parse("2026-12-01T03:00:00Z");

	private MockRestServiceServer server;
	private PortOneIdentityVerificationClient client;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		client = new PortOneIdentityVerificationClient(builder.build(), properties("test-secret"),
				Clock.fixed(NOW, ZoneOffset.UTC));
	}

	@Test
	void 인증을_마친_본인인증이면_이름과_숫자만_남긴_휴대폰_번호를_준다() {
		server.expect(requestTo(BASE_URL + "/identity-verifications/identity-verification-1"))
				.andExpect(method(HttpMethod.GET))
				.andExpect(header("Authorization", "PortOne test-secret"))
				.andRespond(withSuccess("""
						{"status":"VERIFIED","id":"identity-verification-1",
						 "verifiedCustomer":{"name":" 김이음 ","phoneNumber":"010-1234-5678","birthDate":"1990-01-02",
						                     "gender":"MALE","isForeigner":false,"ci":"ci-value","di":"di-value"},
						 "verifiedAt":"2026-12-01T02:58:00Z"}
						""", MediaType.APPLICATION_JSON));

		VerifiedIdentity identity = client.fetch("identity-verification-1");

		assertThat(identity.name()).isEqualTo("김이음");
		assertThat(identity.phone()).isEqualTo("01012345678");
		assertThat(identity.birthDate()).isEqualTo(LocalDate.of(1990, 1, 2));
		assertThat(identity.verificationId()).isEqualTo("identity-verification-1");
		server.verify();
	}

	@Test
	void 인증을_마치지_않았거나_없거나_오래된_본인인증은_받지_않는다() {
		server.expect(requestTo(BASE_URL + "/identity-verifications/ready"))
				.andRespond(withSuccess("{\"status\":\"READY\",\"id\":\"ready\"}", MediaType.APPLICATION_JSON));
		server.expect(requestTo(BASE_URL + "/identity-verifications/missing"))
				.andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
						.body("{\"type\":\"IDENTITY_VERIFICATION_NOT_FOUND\",\"message\":\"없음\"}"));
		// 인증한 지 10분이 넘었다.
		server.expect(requestTo(BASE_URL + "/identity-verifications/old"))
				.andRespond(withSuccess("""
						{"status":"VERIFIED","verifiedCustomer":{"name":"김이음","phoneNumber":"01012345678"},
						 "verifiedAt":"2026-12-01T02:40:00Z"}
						""", MediaType.APPLICATION_JSON));

		expectFailure("ready", ErrorCode.IDENTITY_VERIFICATION_FAILED);
		expectFailure("missing", ErrorCode.IDENTITY_VERIFICATION_FAILED);
		expectFailure("old", ErrorCode.IDENTITY_VERIFICATION_FAILED);
		server.verify();

		// 경로에 넣을 수 없는 글자는 포트원에 묻지도 않는다.
		expectFailure("../payments", ErrorCode.IDENTITY_VERIFICATION_FAILED);
	}

	@Test
	void 키가_틀렸거나_포트원이_응답하지_않으면_잠시_후_다시_시도하라고_한다() {
		server.expect(requestTo(BASE_URL + "/identity-verifications/unauthorized"))
				.andRespond(withStatus(HttpStatus.UNAUTHORIZED));
		server.expect(requestTo(BASE_URL + "/identity-verifications/down"))
				.andRespond(withStatus(HttpStatus.BAD_GATEWAY));

		expectFailure("unauthorized", ErrorCode.IDENTITY_PROVIDER_UNAVAILABLE);
		expectFailure("down", ErrorCode.IDENTITY_PROVIDER_UNAVAILABLE);
		server.verify();
	}

	@Test
	void 키가_없으면_본인인증을_쓸_수_없다고_한다() {
		PortOneIdentityVerificationClient notConfigured = new PortOneIdentityVerificationClient(RestClient.create(),
				properties(""), Clock.fixed(NOW, ZoneOffset.UTC));

		assertThat(notConfigured.configured()).isFalse();
		assertThatThrownBy(() -> notConfigured.fetch("identity-verification-1"))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.IDENTITY_VERIFICATION_NOT_CONFIGURED));
	}

	private void expectFailure(String identityVerificationId, ErrorCode expected) {
		assertThatThrownBy(() -> client.fetch(identityVerificationId))
				.isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}

	private static IdentityVerificationProperties properties(String apiSecret) {
		return new IdentityVerificationProperties(new IdentityVerificationProperties.Portone(apiSecret, BASE_URL),
				Duration.ofMinutes(10));
	}
}
