package com.example.shopping.domain.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

/** 토스페이먼츠 계좌인증(#241). 정해 둔 토스 응답으로 예금주 확인·점검 시간·오류를 확인한다. */
class TossBankAccountVerifierTests {

	private static final String BASE_URL = "https://api.tosspayments.com";
	private static final String SECRET_KEY = "test_sk_dummy";
	private static final RefundAccount ACCOUNT = new RefundAccount("20", "1002123456789", "홍길동");

	private MockRestServiceServer server;
	private TossBankAccountVerifier verifier;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
		server = MockRestServiceServer.bindTo(builder).build();
		verifier = new TossBankAccountVerifier(builder.build(), new TossProperties(SECRET_KEY, BASE_URL), true);
	}

	@Test
	void 예금주_확인은_시크릿_키로_은행_코드와_계좌번호와_예금주를_보내고_일치_여부를_받는다() {
		String basic = Base64.getEncoder().encodeToString((SECRET_KEY + ":").getBytes(StandardCharsets.UTF_8));
		server.expect(requestTo(BASE_URL + "/v2/bank-accounts/verify-holder-name"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("Authorization", "Basic " + basic))
				.andExpect(content().json("""
						{"bankCode":"20","accountNumber":"1002123456789","holderName":"홍길동"}
						"""))
				.andRespond(withSuccess("{\"isValid\":true}", MediaType.APPLICATION_JSON));
		server.expect(requestTo(BASE_URL + "/v2/bank-accounts/verify-holder-name"))
				.andRespond(withSuccess("{\"isValid\":false}", MediaType.APPLICATION_JSON));

		assertThat(verifier.matches(ACCOUNT)).isTrue();
		assertThat(verifier.matches(ACCOUNT)).isFalse();
		server.verify();
	}

	@Test
	void 은행_점검_시간이나_장애는_잠시_후_다시_시도하라고_하고_잘못된_계좌는_계좌를_확인하라고_한다() {
		server.expect(requestTo(BASE_URL + "/v2/bank-accounts/verify-holder-name"))
				.andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body("""
						{"code":"NOT_AVAILABLE_BANK_ACCOUNT_VERIFICATION","message":"은행계좌 검증 서비스를 이용할 수 없습니다."}
						"""));
		server.expect(requestTo(BASE_URL + "/v2/bank-accounts/verify-holder-name"))
				.andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
						.body("{\"code\":\"INVALID_BANK\",\"message\":\"유효하지 않은 은행입니다.\"}"));
		server.expect(requestTo(BASE_URL + "/v2/bank-accounts/verify-holder-name"))
				.andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

		expectFailure(ErrorCode.BANK_ACCOUNT_VERIFICATION_UNAVAILABLE);
		expectFailure(ErrorCode.REFUND_ACCOUNT_INVALID);
		expectFailure(ErrorCode.BANK_ACCOUNT_VERIFICATION_UNAVAILABLE);
		server.verify();
	}

	@Test
	void 계좌인증을_켜지_않았으면_확인하지_않는다() {
		TossBankAccountVerifier disabled = new TossBankAccountVerifier(RestClient.create(),
				new TossProperties(SECRET_KEY, BASE_URL), false);

		assertThat(disabled.enabled()).isFalse();
		assertThatThrownBy(() -> disabled.matches(ACCOUNT)).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.BANK_ACCOUNT_VERIFICATION_NOT_CONFIGURED));
	}

	private void expectFailure(ErrorCode expected) {
		assertThatThrownBy(() -> verifier.matches(ACCOUNT)).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(expected));
	}
}
