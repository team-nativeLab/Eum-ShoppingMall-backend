package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.member.entity.RefreshToken;
import com.example.shopping.domain.member.service.AuthService;
import com.example.shopping.domain.member.service.RefreshTokenService;
import com.example.shopping.global.exception.BusinessException;
import com.jayway.jsonpath.JsonPath;

/**
 * 로그아웃은 그 로그인 세션(토큰 계열)에서 재발급된 Refresh·Access 토큰을 모두 폐기한다. 재발급 응답을 받지 못해
 * 클라이언트가 이전 토큰만 가진 채 로그아웃해도 서버가 새로 만든 토큰이 남지 않는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RefreshTokenFamilyTests {

	private static final String EMAIL = "family-member@example.com";
	private static final String PASSWORD = "test-pass-1234";
	private static final String LOGIN_BODY = "{\"email\":\"" + EMAIL + "\",\"password\":\"" + PASSWORD + "\"}";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private RefreshTokenService refreshTokenService;

	@Autowired
	private AuthService authService;

	@Test
	void 재발급_응답을_못_받고_이전_토큰으로_로그아웃해도_새_Refresh와_Access_토큰을_쓸_수_없다() throws Exception {
		insertMember();
		Tokens first = login();
		// 서버는 재발급을 마쳤지만 응답이 클라이언트에 닿지 않았다고 본다.
		Tokens lost = tokens(refresh(first.refresh()).andExpect(status().isOk()));

		logout(first.refresh(), null).andExpect(status().isOk());

		refresh(lost.refresh()).andExpect(status().isUnauthorized());
		me(lost.access()).andExpect(status().isUnauthorized());
		me(first.access()).andExpect(status().isUnauthorized());
	}

	@Test
	void Access_토큰만_보내_로그아웃해도_그_세션의_Refresh_토큰을_쓸_수_없다() throws Exception {
		insertMember();
		Tokens session = login();

		mockMvc.perform(post("/api/v1/auth/logout").header(HttpHeaders.AUTHORIZATION, "Bearer " + session.access()))
				.andExpect(status().isOk());

		refresh(session.refresh()).andExpect(status().isUnauthorized());
	}

	@Test
	void 로그아웃은_다른_기기의_로그인을_끝내지_않는다() throws Exception {
		insertMember();
		Tokens phone = login();
		Tokens tablet = login();

		logout(phone.refresh(), phone.access()).andExpect(status().isOk());

		me(tablet.access()).andExpect(status().isOk());
		refresh(tablet.refresh()).andExpect(status().isOk());
	}

	@Test
	void 로그아웃은_같은_요청을_다시_보내거나_모르는_토큰이어도_200이다() throws Exception {
		insertMember();
		Tokens session = login();

		logout(session.refresh(), session.access()).andExpect(status().isOk());
		logout(session.refresh(), session.access()).andExpect(status().isOk());
		logout("unknown-refresh-token", "not-a-jwt").andExpect(status().isOk());
	}

	@Test
	void 재발급_도중에_로그아웃되면_새로_만든_토큰을_지우고_401이다() throws Exception {
		long memberId = insertMember();
		Tokens session = login();
		RefreshToken consumed = refreshTokenService.consume(session.refresh());

		// 이전 토큰을 사용 처리한 직후, 새 토큰을 넣기 전에 로그아웃이 끝났다.
		authService.logout(session.refresh(), null);
		String issued = refreshTokenService.issue(memberId, 0, consumed.getFamilyId());

		assertThatThrownBy(() -> refreshTokenService.confirmNotRevoked(consumed))
				.isInstanceOf(BusinessException.class);
		refresh(issued).andExpect(status().isUnauthorized());
	}

	@Test
	void 사용한_토큰은_Refresh_수명_동안_남아_그_계열을_찾을_수_있다() throws Exception {
		insertMember();
		Tokens first = login();
		refresh(first.refresh()).andExpect(status().isOk());
		LocalDateTime now = LocalDateTime.now();
		// 사용한 토큰의 만료 시각은 지났지만 사용한 지 13일이므로 남긴다.
		jdbcTemplate.update("update refresh_token set used_at = ?, expires_at = ? where used_at is not null",
				now.minusDays(13), now.minusDays(1));

		refreshTokenService.purgeExpired();

		assertThat(count("used_at is not null")).isEqualTo(1);
		jdbcTemplate.update("update refresh_token set used_at = ? where used_at is not null", now.minusDays(15));
		refreshTokenService.purgeExpired();
		assertThat(count("used_at is not null")).isZero();
		assertThat(count("used_at is null")).isEqualTo(1);
	}

	@Test
	void 탈퇴하면_모든_기기의_Refresh와_Access_토큰을_쓸_수_없다() throws Exception {
		insertMember();
		Tokens phone = login();
		Tokens tablet = login();

		mockMvc.perform(delete("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + phone.access())
						.contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + PASSWORD + "\"}"))
				.andExpect(status().isOk());

		refresh(tablet.refresh()).andExpect(status().isUnauthorized());
		me(tablet.access()).andExpect(status().isUnauthorized());
		assertThat(count("1 = 1")).isZero();
	}

	private Tokens login() throws Exception {
		return tokens(mockMvc.perform(post("/api/v1/app/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content(LOGIN_BODY)).andExpect(status().isOk()));
	}

	private ResultActions refresh(String refreshToken) throws Exception {
		return mockMvc.perform(post("/api/v1/app/auth/refresh").contentType(MediaType.APPLICATION_JSON)
				.content("{\"refreshToken\":\"" + refreshToken + "\"}"));
	}

	private ResultActions logout(String refreshToken, String accessToken) throws Exception {
		var request = post("/api/v1/app/auth/logout").contentType(MediaType.APPLICATION_JSON)
				.content("{\"refreshToken\":\"" + refreshToken + "\"}");
		if (accessToken != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
		}
		return mockMvc.perform(request);
	}

	private ResultActions me(String accessToken) throws Exception {
		return mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
	}

	private static Tokens tokens(ResultActions result) throws Exception {
		String body = result.andReturn().getResponse().getContentAsString();
		return new Tokens(JsonPath.read(body, "$.data.accessToken"), JsonPath.read(body, "$.data.refreshToken"));
	}

	private long count(String condition) {
		return jdbcTemplate.queryForObject("select count(*) from refresh_token where " + condition, Long.class);
	}

	private long insertMember() {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values (?, ?, '계열회원', 'USER', 'ACTIVE', now(), now())
				""", EMAIL, passwordEncoder.encode(PASSWORD));
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, EMAIL);
	}

	private record Tokens(String access, String refresh) {
	}
}
