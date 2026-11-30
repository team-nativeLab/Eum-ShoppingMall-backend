package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.member.identity.IdentityVerificationClient;
import com.example.shopping.domain.member.identity.VerifiedIdentity;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import jakarta.persistence.EntityManager;

/** 휴대폰 본인인증(#239): 가입, 계정 찾기, 비밀번호 재설정, 휴대폰 번호 변경. 포트원 조회는 정해 둔 결과로 바꾼다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class IdentityVerificationApiTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private EntityManager entityManager;

	@MockitoBean
	private IdentityVerificationClient identityVerificationClient;

	@BeforeEach
	void setUp() {
		given(identityVerificationClient.configured()).willReturn(true);
		verified("iv-signup", "01012345678");
		verified("iv-find", "01012345678");
		verified("iv-reset", "01012345678");
		verified("iv-phone", "01099998888");
	}

	@Test
	void 본인인증으로_가입하면_인증한_이름과_번호로_가입하고_같은_인증은_다시_쓸_수_없다() throws Exception {
		send(post("/api/v1/auth/signup"), null, """
				{"email":"identity@example.com","password":"test-pass-1234","name":"아무개","phone":"010-0000-0000",
				 "termsAgreed":true,"privacyAgreed":true,"identityVerificationId":"iv-signup"}
				""").andExpect(status().isCreated());
		long memberId = memberId("identity@example.com");
		assertThat(jdbcTemplate.queryForMap("select name, phone, phone_verified_at from member where id = ?", memberId))
				.containsEntry("NAME", "김이음").containsEntry("PHONE", "01012345678")
				.hasEntrySatisfying("PHONE_VERIFIED_AT", value -> assertThat(value).isNotNull());
		mockMvc.perform(get("/api/v1/me").with(member(memberId)))
				.andExpect(jsonPath("$.data.phoneVerified").value(true));

		// 이미 쓴 본인인증은 다른 곳에도 쓸 수 없다.
		send(post("/api/v1/auth/find-email/identity"), null, "{\"identityVerificationId\":\"iv-signup\"}")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("IDENTITY_VERIFICATION_ALREADY_USED"));
	}

	@Test
	void 본인인증으로_계정을_찾으면_이메일을_바로_준다() throws Exception {
		long memberId = insertMember("found@example.com", "김 이음", "01012345678");
		insertMember("other-name@example.com", "다른사람", "01012345678");
		jdbcTemplate.update("""
				insert into member_social_account (member_id, provider, provider_user_id, email, created_at, updated_at)
				values (?, 'KAKAO', 'kakao-1', 'found@example.com', now(), now())
				""", memberId);

		send(post("/api/v1/auth/find-email/identity"), null, "{\"identityVerificationId\":\"iv-find\"}")
				.andExpect(status().isOk())
				// 이름은 공백을 빼고 비교한다. 이름이 다른 계정은 찾지 않는다.
				.andExpect(jsonPath("$.data.accounts.length()").value(1))
				.andExpect(jsonPath("$.data.accounts[0].email").value("found@example.com"))
				.andExpect(jsonPath("$.data.accounts[0].hasPassword").value(true))
				.andExpect(jsonPath("$.data.accounts[0].socialProviders[0]").value("KAKAO"));
	}

	@Test
	void 본인인증으로_비밀번호를_바꾸려면_가입한_이름과_번호가_같아야_한다() throws Exception {
		insertMember("reset@example.com", "김이음", "01012345678");
		insertMember("someone@example.com", "김이음", "01055556666");

		// 번호가 다른 계정이면 거절하고, 본인인증은 쓰지 않은 것으로 둔다.
		send(post("/api/v1/auth/password-reset/identity"), null, resetBody("someone@example.com"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("IDENTITY_MISMATCH"));
		send(post("/api/v1/auth/password-reset/identity"), null, resetBody("reset@example.com"))
				.andExpect(status().isOk());

		String hash = jdbcTemplate.queryForObject("select password_hash from member where email = 'reset@example.com'",
				String.class);
		assertThat(passwordEncoder.matches("new-pass-5678", hash)).isTrue();
	}

	@Test
	void 본인인증으로_번호를_바꾸면_확인된_번호가_되고_그냥_고치면_확인이_풀린다() throws Exception {
		long memberId = insertMember("phone@example.com", "김이음", "01012345678");

		send(put("/api/v1/me/phone"), member(memberId), "{\"identityVerificationId\":\"iv-phone\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.phone").value("01099998888"))
				.andExpect(jsonPath("$.data.phoneVerified").value(true));

		send(patch("/api/v1/me"), member(memberId), "{\"phone\":\"010-1111-2222\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.phoneVerified").value(false));
	}

	@Test
	void 본인인증을_확인할_수_없거나_설정하지_않았으면_알려_준다() throws Exception {
		given(identityVerificationClient.fetch("iv-bad"))
				.willThrow(new BusinessException(ErrorCode.IDENTITY_VERIFICATION_FAILED));
		send(post("/api/v1/auth/find-email/identity"), null, "{\"identityVerificationId\":\"iv-bad\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("IDENTITY_VERIFICATION_FAILED"));

		given(identityVerificationClient.configured()).willReturn(false);
		send(post("/api/v1/auth/find-email/identity"), null, "{\"identityVerificationId\":\"iv-find\"}")
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("IDENTITY_VERIFICATION_NOT_CONFIGURED"));
		// 본인인증을 보내지 않은 가입은 그대로 된다(필수 설정이 꺼져 있을 때).
		send(post("/api/v1/auth/signup"), null, """
				{"email":"plain@example.com","password":"test-pass-1234","name":"홍길동",
				 "termsAgreed":true,"privacyAgreed":true}
				""").andExpect(status().isCreated());
	}

	private static String resetBody(String email) {
		return """
				{"identityVerificationId":"iv-reset","email":"%s","newPassword":"new-pass-5678"}
				""".formatted(email);
	}

	private void verified(String identityVerificationId, String phone) {
		given(identityVerificationClient.fetch(identityVerificationId))
				.willReturn(new VerifiedIdentity(identityVerificationId, "김이음", phone, null));
	}

	private ResultActions send(MockHttpServletRequestBuilder request, RequestPostProcessor user, String body)
			throws Exception {
		request.contentType(MediaType.APPLICATION_JSON).content(body);
		ResultActions result = mockMvc.perform(user == null ? request : request.with(user));
		entityManager.clear();
		return result;
	}

	private long memberId(String email) {
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private long insertMember(String email, String name, String phone) {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, phone, role, status, created_at, updated_at)
				values (?, ?, ?, ?, 'USER', 'ACTIVE', now(), now())
				""", email, passwordEncoder.encode("old-pass-1234"), name, phone);
		return memberId(email);
	}

	private static RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}
}
