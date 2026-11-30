package com.example.shopping.domain.member.identity;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.extern.slf4j.Slf4j;

/**
 * 포트원(PortOne) V2 본인인증 조회(#239). GET /identity-verifications/{id}, 헤더 Authorization: PortOne {API Secret}.
 * 상태가 VERIFIED이고 인증한 지 maxAge 안인 결과만 받는다. 인증 ID는 로그에 남기지 않는다.
 */
@Slf4j
public class PortOneIdentityVerificationClient implements IdentityVerificationClient {

	static final String PATH = "/identity-verifications/{identityVerificationId}";
	/** 프론트가 만드는 인증 ID 형식(예: identity-verification-{UUID}). 경로에 넣으므로 다른 글자는 받지 않는다. */
	private static final Pattern ID = Pattern.compile("^[A-Za-z0-9_-]{1,100}$");

	private final RestClient restClient;
	private final IdentityVerificationProperties properties;
	private final Clock clock;

	public PortOneIdentityVerificationClient(RestClient restClient, IdentityVerificationProperties properties,
			Clock clock) {
		this.restClient = restClient;
		this.properties = properties;
		this.clock = clock;
	}

	@Override
	public boolean configured() {
		return properties.portone().configured();
	}

	@Override
	public VerifiedIdentity fetch(String identityVerificationId) {
		if (!configured()) {
			throw new BusinessException(ErrorCode.IDENTITY_VERIFICATION_NOT_CONFIGURED);
		}
		if (identityVerificationId == null || !ID.matcher(identityVerificationId).matches()) {
			throw new BusinessException(ErrorCode.IDENTITY_VERIFICATION_FAILED);
		}
		Response response = request(identityVerificationId);
		if (response == null || !"VERIFIED".equals(response.status()) || response.verifiedCustomer() == null) {
			throw new BusinessException(ErrorCode.IDENTITY_VERIFICATION_FAILED);
		}
		Customer customer = response.verifiedCustomer();
		if (!StringUtils.hasText(customer.name()) || !StringUtils.hasText(customer.phoneNumber())) {
			throw new BusinessException(ErrorCode.IDENTITY_VERIFICATION_FAILED);
		}
		Instant verifiedAt = instant(response.verifiedAt());
		if (verifiedAt != null && verifiedAt.plus(properties.maxAge()).isBefore(clock.instant())) {
			throw new BusinessException(ErrorCode.IDENTITY_VERIFICATION_FAILED);
		}
		return new VerifiedIdentity(identityVerificationId, customer.name().trim(),
				customer.phoneNumber().replaceAll("[^0-9]", ""), date(customer.birthDate()));
	}

	private Response request(String identityVerificationId) {
		try {
			return restClient.get()
					.uri(properties.portone().baseUrl() + PATH, identityVerificationId)
					.header(HttpHeaders.AUTHORIZATION, "PortOne " + properties.portone().apiSecret())
					.retrieve()
					.body(Response.class);
		} catch (RestClientResponseException e) {
			HttpStatusCode status = e.getStatusCode();
			if (status.value() == 401 || status.value() == 403) {
				log.error("포트원 본인인증 조회가 거절됐습니다(status={}). PORTONE_API_SECRET을 확인하세요.", status.value());
				throw new BusinessException(ErrorCode.IDENTITY_PROVIDER_UNAVAILABLE);
			}
			if (status.is4xxClientError()) {
				// 없는 인증 ID이거나 다른 상점의 인증
				throw new BusinessException(ErrorCode.IDENTITY_VERIFICATION_FAILED);
			}
			log.warn("포트원 본인인증 조회 실패(status={})", status.value());
			throw new BusinessException(ErrorCode.IDENTITY_PROVIDER_UNAVAILABLE);
		} catch (ResourceAccessException e) {
			log.warn("포트원 본인인증 조회 연결 실패: {}", e.getClass().getSimpleName());
			throw new BusinessException(ErrorCode.IDENTITY_PROVIDER_UNAVAILABLE);
		}
	}

	private static Instant instant(String value) {
		if (!StringUtils.hasText(value)) {
			return null;
		}
		try {
			return OffsetDateTime.parse(value).toInstant();
		} catch (DateTimeParseException e) {
			return null;
		}
	}

	private static LocalDate date(String value) {
		if (!StringUtils.hasText(value)) {
			return null;
		}
		try {
			return LocalDate.parse(value);
		} catch (DateTimeParseException e) {
			return null;
		}
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Response(String status, Customer verifiedCustomer, String verifiedAt) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Customer(String name, String phoneNumber, String birthDate) {
	}
}
