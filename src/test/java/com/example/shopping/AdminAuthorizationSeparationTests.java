package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.example.shopping.global.security.ApiPolicy;

/**
 * 4-4: 회원(USER) Access 토큰으로는 관리자 API(/api/v1/admin/**)와 관리자 업로드(/api/v1/uploads/**)를 하나도 부를 수 없다.
 * 실제 등록된 엔드포인트를 모두 읽어 메서드마다 보낸다. 로그인 없이 부르는 관리자 인증 API(OTP·재발급·로그아웃)는 뺀다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AdminAuthorizationSeparationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	private RequestMappingHandlerMapping handlerMapping;

	private long customerId;

	@BeforeEach
	void setUp() {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values ('separation-user@example.com', 'hash', '회원', 'USER', 'ACTIVE', now(), now())
				""");
		customerId = jdbcTemplate.queryForObject("select id from member where email = 'separation-user@example.com'",
				Long.class);
	}

	@Test
	void 회원_토큰은_모든_관리자_API에서_403이고_토큰이_없으면_401이다() throws Exception {
		RequestPostProcessor customer = jwt().jwt(token -> token.subject(String.valueOf(customerId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
		List<String> endpoints = adminEndpoints();
		List<String> allowed = new ArrayList<>();
		List<String> notUnauthorized = new ArrayList<>();
		for (String endpoint : endpoints) {
			String[] parts = endpoint.split(" ", 2);
			HttpMethod method = HttpMethod.valueOf(parts[0]);
			String path = parts[1].replaceAll("\\{[^}]+}", "1");
			int withCustomer = mockMvc.perform(request(method, path).with(customer)
							.contentType(MediaType.APPLICATION_JSON).content("{}"))
					.andReturn().getResponse().getStatus();
			if (withCustomer != 401 && withCustomer != 403) {
				allowed.add(endpoint + " -> " + withCustomer);
			}
			int anonymousStatus = mockMvc.perform(request(method, path).with(anonymous())
							.contentType(MediaType.APPLICATION_JSON).content("{}"))
					.andReturn().getResponse().getStatus();
			if (anonymousStatus != 401) {
				notUnauthorized.add(endpoint + " -> " + anonymousStatus);
			}
		}
		// 관리자 API 전부(이 브랜치 기준 96개)를 읽었는지
		assertThat(endpoints).hasSizeGreaterThan(90)
				.contains("GET /api/v1/admin/purchase-orders", "POST /api/v1/admin/purchase-orders/mark-sent",
						"GET /api/v1/admin/review-reports", "PATCH /api/v1/admin/review-reports/{reportId}",
						"GET /api/v1/admin/points/idempotency-keys/{idempotencyKey}",
						"PATCH /api/v1/admin/users/{userId}/role", "DELETE /api/v1/admin/users/{userId}/mfa",
						"POST /api/v1/uploads", "POST /api/v1/uploads/presigned-url");
		assertThat(allowed).as("회원 토큰으로 열리는 관리자 API").isEmpty();
		assertThat(notUnauthorized).as("토큰 없이 401이 아닌 관리자 API").isEmpty();
	}

	/** 등록된 관리자 API "METHOD 경로" 목록 */
	private List<String> adminEndpoints() {
		TreeSet<String> endpoints = new TreeSet<>();
		handlerMapping.getHandlerMethods().forEach((info, handler) -> {
			for (String pattern : info.getPatternValues()) {
				boolean admin = ApiPolicy.matches(ApiPolicy.ADMIN_API, pattern.replaceAll("\\{[^}]+}", "1"));
				if (!admin || ApiPolicy.ADMIN_AUTH.contains(pattern)) {
					continue;
				}
				for (RequestMethod method : info.getMethodsCondition().getMethods()) {
					endpoints.add(method.name() + " " + pattern);
				}
			}
		});
		return new ArrayList<>(endpoints);
	}
}
