package com.example.shopping.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.security.KeyPairGenerator;
import java.time.Clock;
import java.util.Base64;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.example.shopping.domain.notification.push.FcmPushSender;
import com.example.shopping.domain.notification.push.PushMessage;
import com.example.shopping.domain.notification.push.PushResult;

/** FCM HTTP v1 발송: 서비스 계정 키로 OAuth 토큰을 받아 쓰고, 무효 토큰을 알린다. */
class FcmPushSenderTests {

	private static final String TOKEN_URI = "https://oauth2.test/token";
	private static final String SEND_URL = "https://fcm.test/v1/projects/eum-test/messages:send";
	private static final PushMessage MESSAGE = new PushMessage("ORDER_SHIPPED", "상품이 발송되었습니다", "주문 A-1 상품을 보냈습니다.",
			"/mypage/orders/A-1");

	private MockRestServiceServer server;
	private FcmPushSender sender;

	@BeforeEach
	void setUp() throws Exception {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
		generator.initialize(2048);
		String pem = "-----BEGIN PRIVATE KEY-----\\n"
				+ Base64.getEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded())
				+ "\\n-----END PRIVATE KEY-----\\n";
		String serviceAccount = """
				{"type":"service_account","project_id":"eum-test","private_key_id":"key-1","private_key":"%s",
				 "client_email":"push@eum-test.iam.gserviceaccount.com","token_uri":"%s"}
				""".formatted(pem, TOKEN_URI);
		RestClient.Builder builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		sender = new FcmPushSender(builder.build(), Clock.systemUTC(), serviceAccount, "https://fcm.test/");
	}

	@Test
	void OAuth_토큰을_한_번_받아_두고_FCM_v1으로_보낸다() {
		server.expect(once(), requestTo(TOKEN_URI))
				.andExpect(method(HttpMethod.POST))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
				.andExpect(content().string(org.hamcrest.Matchers.containsString(
						"grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer")))
				.andRespond(withSuccess("{\"access_token\":\"access-1\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
		for (String token : new String[] { "device-token-1", "device-token-2" }) {
			server.expect(once(), requestTo(SEND_URL))
					.andExpect(method(HttpMethod.POST))
					.andExpect(header("Authorization", "Bearer access-1"))
					.andExpect(jsonPath("$.message.token").value(token))
					.andExpect(jsonPath("$.message.notification.title").value("상품이 발송되었습니다"))
					.andExpect(jsonPath("$.message.data.type").value("ORDER_SHIPPED"))
					.andExpect(jsonPath("$.message.data.linkPath").value("/mypage/orders/A-1"))
					.andRespond(withSuccess("{\"name\":\"projects/eum-test/messages/1\"}", MediaType.APPLICATION_JSON));
		}

		assertThat(sender.send("device-token-1", MESSAGE)).isEqualTo(PushResult.SENT);
		assertThat(sender.send("device-token-2", MESSAGE)).isEqualTo(PushResult.SENT);
		server.verify();
	}

	@Test
	void 지워진_앱의_토큰은_INVALID_TOKEN이고_그_밖의_실패는_FAILED다() {
		server.expect(once(), requestTo(TOKEN_URI))
				.andRespond(withSuccess("{\"access_token\":\"access-1\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
		server.expect(once(), requestTo(SEND_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(
				MediaType.APPLICATION_JSON).body("{\"error\":{\"status\":\"NOT_FOUND\",\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}"));
		server.expect(once(), requestTo(SEND_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

		assertThat(sender.send("stale-token", MESSAGE)).isEqualTo(PushResult.INVALID_TOKEN);
		assertThat(sender.send("device-token", MESSAGE)).isEqualTo(PushResult.FAILED);
		server.verify();
	}

	@Test
	void 구글_인증이_실패하면_기기_토큰을_무효로_보지_않는다() {
		server.expect(once(), requestTo(TOKEN_URI)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
				.contentType(MediaType.APPLICATION_JSON)
				.body("{\"error\":\"invalid_grant\",\"error_description\":\"INVALID_ARGUMENT: Invalid JWT Signature.\"}"));

		assertThat(sender.send("device-token", MESSAGE)).isEqualTo(PushResult.FAILED);
		server.verify();
	}

	@Test
	void 키에_필수_값이_없으면_서버가_뜨지_않는다() {
		assertThatThrownBy(() -> new FcmPushSender(RestClient.create(), Clock.systemUTC(), "{\"project_id\":\"p\"}",
				"https://fcm.test")).isInstanceOf(IllegalStateException.class).hasMessageContaining("private_key");
		assertThatThrownBy(() -> new FcmPushSender(RestClient.create(), Clock.systemUTC(), "not json",
				"https://fcm.test")).isInstanceOf(IllegalStateException.class);
	}
}
