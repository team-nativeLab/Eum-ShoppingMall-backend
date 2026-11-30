package com.example.shopping.domain.payment.gateway;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.extern.slf4j.Slf4j;

/**
 * 토스페이먼츠 계좌인증(#241). POST /v2/bank-accounts/verify-holder-name에 은행 코드·계좌번호·예금주를 보내 isValid를 받는다.
 * 결제와 같은 시크릿 키를 Basic 인증으로 보낸다. 결제 서비스와 따로 신청해야 하므로 켜 둔 경우에만 쓴다.
 * 은행 점검 시간(매일 23:30~00:30)에는 NOT_AVAILABLE_BANK_ACCOUNT_VERIFICATION이 올 수 있다. 계좌번호·예금주는 로그에 남기지 않는다.
 */
@Slf4j
public class TossBankAccountVerifier implements BankAccountVerifier {

	static final String PATH = "/v2/bank-accounts/verify-holder-name";
	private static final String NOT_AVAILABLE = "NOT_AVAILABLE_BANK_ACCOUNT_VERIFICATION";

	private final RestClient restClient;
	private final TossProperties properties;
	private final boolean enabled;

	public TossBankAccountVerifier(RestClient restClient, TossProperties properties, boolean enabled) {
		this.restClient = restClient;
		this.properties = properties;
		this.enabled = enabled;
	}

	@Override
	public boolean enabled() {
		return enabled && StringUtils.hasText(properties.secretKey());
	}

	@Override
	public boolean matches(RefundAccount account) {
		if (!enabled()) {
			throw new BusinessException(ErrorCode.BANK_ACCOUNT_VERIFICATION_NOT_CONFIGURED);
		}
		String basicAuth = Base64.getEncoder()
				.encodeToString((properties.secretKey() + ":").getBytes(StandardCharsets.UTF_8));
		try {
			Result result = restClient.post()
					.uri(PATH)
					.header(HttpHeaders.AUTHORIZATION, "Basic " + basicAuth)
					.contentType(MediaType.APPLICATION_JSON)
					.body(Map.of("bankCode", account.bankCode(), "accountNumber", account.accountNumber(),
							"holderName", account.holderName()))
					.retrieve()
					.body(Result.class);
			if (result == null || result.isValid() == null) {
				throw new BusinessException(ErrorCode.BANK_ACCOUNT_VERIFICATION_UNAVAILABLE);
			}
			return result.isValid();
		} catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
			log.error("토스페이먼츠 계좌인증이 거절됐습니다(status={}). 시크릿 키와 계좌인증 서비스 신청을 확인하세요.",
					e.getStatusCode().value());
			throw new BusinessException(ErrorCode.BANK_ACCOUNT_VERIFICATION_UNAVAILABLE);
		} catch (HttpClientErrorException e) {
			if (e.getResponseBodyAsString().contains(NOT_AVAILABLE)) {
				throw new BusinessException(ErrorCode.BANK_ACCOUNT_VERIFICATION_UNAVAILABLE);
			}
			// 은행 코드·계좌번호가 틀렸거나 없는 계좌
			throw new BusinessException(ErrorCode.REFUND_ACCOUNT_INVALID);
		} catch (RestClientException e) {
			log.warn("토스페이먼츠 계좌인증 호출 실패: {}", e.getClass().getSimpleName());
			throw new BusinessException(ErrorCode.BANK_ACCOUNT_VERIFICATION_UNAVAILABLE);
		}
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Result(Boolean isValid) {
	}
}
