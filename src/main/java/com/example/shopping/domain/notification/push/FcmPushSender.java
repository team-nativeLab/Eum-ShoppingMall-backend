package com.example.shopping.domain.notification.push;

import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * FCM HTTP v1 API로 앱 푸시를 보낸다. 안드로이드·iOS 모두 FCM이 전달한다(iOS는 Firebase에 APNs 키를 등록해 둔다).
 * 서비스 계정 키로 서명한 JWT를 구글 OAuth 토큰으로 바꿔 쓰고, 토큰은 만료 1분 전까지 다시 쓴다.
 * 등록 토큰과 서비스 계정 키는 로그에 남기지 않는다.
 */
@Slf4j
public class FcmPushSender implements PushSender {

	static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
	private static final String JWT_BEARER = "urn:ietf:params:oauth:grant-type:jwt-bearer";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final RestClient restClient;
	private final Clock clock;
	private final String sendUrl;
	private final String clientEmail;
	private final String privateKeyId;
	private final String tokenUri;
	private final RSAPrivateKey privateKey;

	private String accessToken;
	private Instant accessTokenExpiresAt = Instant.EPOCH;

	/**
	 * @param serviceAccountJson Firebase 콘솔 → 프로젝트 설정 → 서비스 계정에서 받은 키 파일 내용
	 * @param fcmBaseUrl         https://fcm.googleapis.com (테스트에서 바꾼다)
	 */
	public FcmPushSender(RestClient restClient, Clock clock, String serviceAccountJson, String fcmBaseUrl) {
		this.restClient = restClient;
		this.clock = clock;
		JsonNode account;
		try {
			account = JSON.readTree(serviceAccountJson);
		} catch (RuntimeException e) {
			throw new IllegalStateException("FCM 서비스 계정 키를 JSON으로 읽을 수 없습니다. 키 파일 내용을 base64로 넣어 주세요.");
		}
		String projectId = text(account, "project_id");
		this.clientEmail = text(account, "client_email");
		this.privateKeyId = text(account, "private_key_id");
		this.tokenUri = StringUtils.hasText(text(account, "token_uri")) ? text(account, "token_uri")
				: "https://oauth2.googleapis.com/token";
		String privateKeyPem = text(account, "private_key");
		if (!StringUtils.hasText(projectId) || !StringUtils.hasText(clientEmail) || !StringUtils.hasText(privateKeyPem)) {
			throw new IllegalStateException("FCM 서비스 계정 키에 project_id, client_email, private_key가 모두 있어야 합니다.");
		}
		this.privateKey = parsePrivateKey(privateKeyPem);
		this.sendUrl = fcmBaseUrl.replaceAll("/+$", "") + "/v1/projects/" + projectId + "/messages:send";
	}

	@Override
	public boolean isConfigured() {
		return true;
	}

	@Override
	public PushResult send(String token, PushMessage message) {
		Map<String, String> data = new LinkedHashMap<>();
		data.put("type", message.type());
		if (message.linkPath() != null) {
			data.put("linkPath", message.linkPath());
		}
		Map<String, Object> body = Map.of("message", Map.of("token", token,
				"notification", Map.of("title", message.title(), "body", message.body()), "data", data));
		String bearer;
		try {
			bearer = accessToken();
		} catch (HttpClientErrorException e) {
			// 서비스 계정 키 문제다. 기기 토큰과 상관없으므로 토큰을 지우지 않는다.
			log.warn("FCM 인증 토큰을 받지 못했습니다: 구글 OAuth 응답 {}", e.getStatusCode().value());
			return PushResult.FAILED;
		} catch (RestClientException | IllegalStateException e) {
			log.warn("FCM 인증 토큰을 받지 못했습니다: {}", e.getClass().getSimpleName());
			return PushResult.FAILED;
		}
		try {
			restClient.post().uri(sendUrl)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
					.contentType(MediaType.APPLICATION_JSON)
					.body(body)
					.retrieve()
					.toBodilessEntity();
			return PushResult.SENT;
		} catch (HttpClientErrorException e) {
			int status = e.getStatusCode().value();
			String error = e.getResponseBodyAsString();
			if (status == 404 || (status == 400 && (error.contains("UNREGISTERED") || error.contains("INVALID_ARGUMENT")))) {
				return PushResult.INVALID_TOKEN;
			}
			if (status == 401) {
				clearAccessToken();
			}
			log.warn("앱 푸시를 보내지 못했습니다: FCM 응답 {}", status);
			return PushResult.FAILED;
		} catch (RestClientException e) {
			log.warn("앱 푸시를 보내지 못했습니다: {}", e.getClass().getSimpleName());
			return PushResult.FAILED;
		}
	}

	/** 구글 OAuth 액세스 토큰. 만료 1분 전까지 다시 쓴다. */
	synchronized String accessToken() {
		Instant now = clock.instant();
		if (accessToken != null && now.isBefore(accessTokenExpiresAt.minusSeconds(60))) {
			return accessToken;
		}
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("grant_type", JWT_BEARER);
		form.add("assertion", signedAssertion(now));
		Map<String, Object> response = restClient.post().uri(tokenUri)
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.body(form)
				.retrieve()
				.body(new ParameterizedTypeReference<Map<String, Object>>() {
				});
		if (response == null || !(response.get("access_token") instanceof String token)) {
			throw new IllegalStateException("구글 OAuth 응답에 access_token이 없습니다.");
		}
		long expiresIn = response.get("expires_in") instanceof Number seconds ? seconds.longValue() : 3600;
		accessToken = token;
		accessTokenExpiresAt = now.plusSeconds(expiresIn);
		return accessToken;
	}

	private synchronized void clearAccessToken() {
		accessToken = null;
	}

	private String signedAssertion(Instant now) {
		JWTClaimsSet claims = new JWTClaimsSet.Builder()
				.issuer(clientEmail)
				.audience(tokenUri)
				.claim("scope", SCOPE)
				.issueTime(Date.from(now))
				.expirationTime(Date.from(now.plusSeconds(3600)))
				.build();
		JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).keyID(privateKeyId)
				.build();
		SignedJWT jwt = new SignedJWT(header, claims);
		try {
			jwt.sign(new RSASSASigner(privateKey));
		} catch (JOSEException e) {
			throw new IllegalStateException("FCM 인증용 JWT에 서명하지 못했습니다.");
		}
		return jwt.serialize();
	}

	private static RSAPrivateKey parsePrivateKey(String pem) {
		String base64 = pem.replace("-----BEGIN PRIVATE KEY-----", "")
				.replace("-----END PRIVATE KEY-----", "")
				.replaceAll("\\s", "");
		try {
			return (RSAPrivateKey) KeyFactory.getInstance("RSA")
					.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
		} catch (Exception e) {
			throw new IllegalStateException("FCM 서비스 계정 키의 private_key를 읽을 수 없습니다.");
		}
	}

	private static String text(JsonNode node, String field) {
		JsonNode value = node.path(field);
		return value.isString() ? value.stringValue() : null;
	}
}
