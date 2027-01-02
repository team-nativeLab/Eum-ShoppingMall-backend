package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;

import com.example.shopping.domain.member.repository.MemberRepository;
import com.example.shopping.domain.member.service.AdminAccountInitializer;
import com.example.shopping.domain.member.service.AdminBootstrapProperties;
import com.example.shopping.domain.member.service.RefreshTokenService;
import com.jayway.jsonpath.JsonPath;

/** 관리자 API. 따로 표시하지 않은 테스트는 관리자 권한으로 호출한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(roles = "ADMIN")
class AdminApiTests {

	private static final String PASSWORD = "test-pass-1234";

	@Autowired
	private MockMvc mockMvc;

	@Value("${upload.dir}")
	private String uploadDir;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private MemberRepository memberRepository;

	@Autowired
	private RefreshTokenService refreshTokenService;

	// ───────── 관리자 로그인·계정 ─────────

	@Test
	@WithAnonymousUser
	void 웹_로그인은_관리자_계정에_관리자_권한과_관리자_세션을_준다() throws Exception {
		long adminId = insertMember("admin@example.com", "관리자", "ADMIN");
		insertMember("member@example.com", "홍길동", "USER");

		// 관리자는 role로 관리자 화면에 보내고, Refresh 토큰은 관리자 쿠키로만 준다(#252).
		var adminResponse = adminLogin("admin@example.com", PASSWORD)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.role").value("ADMIN"))
				.andExpect(jsonPath("$.data.mfaRequired").value(false))
				.andReturn().getResponse();
		assertThat(adminResponse.getHeader(HttpHeaders.SET_COOKIE)).startsWith("admin_refresh_token=");
		String token = JsonPath.read(adminResponse.getContentAsString(), "$.data.accessToken");
		mockMvc.perform(get("/api/v1/admin/categories").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk());

		// 일반 회원은 회원 세션을 받고 관리자 API에 들어오지 못한다.
		String memberBody = adminLogin("member@example.com", PASSWORD)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.role").value("USER"))
				.andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.startsWith("refresh_token=")))
				.andReturn().getResponse().getContentAsString();
		mockMvc.perform(get("/api/v1/admin/categories")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + JsonPath.read(memberBody, "$.data.accessToken")))
				.andExpect(status().isForbidden());
		adminLogin("admin@example.com", "wrong-pass-1234")
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("LOGIN_FAILED"));

		// 관리자 계정의 성공·실패만 감사 로그에 남긴다. 실패는 입력한 이메일만 남기고, 비밀번호는 남기지 않는다.
		var logins = jdbcTemplate.queryForList("""
				select actor_member_id, response_status, details from admin_audit_log
				where action = 'LOGIN' order by id
				""");
		assertThat(logins).extracting(row -> row.get("RESPONSE_STATUS")).containsExactly(200, 401);
		assertThat(logins.get(0).get("ACTOR_MEMBER_ID")).isEqualTo(adminId);
		assertThat(logins.get(1).get("ACTOR_MEMBER_ID")).isNull();
		assertThat((String) logins.get(1).get("DETAILS")).contains("admin@example.com");
		assertThat(logins).allSatisfy(row -> assertThat(String.valueOf(row.get("DETAILS")))
				.doesNotContain(PASSWORD, "wrong-pass-1234"));
	}

	@Test
	@WithAnonymousUser
	void 관리자_계정은_앱_로그인으로_들어올_수_없고_그_시도는_감사_로그에_남긴다() throws Exception {
		insertMember("admin@example.com", "관리자", "ADMIN");
		insertMember("super@example.com", "최고관리자", "SUPER_ADMIN");

		// 관리자는 웹 로그인만 쓴다(#252). 앱 로그인은 비밀번호가 맞아도 틀린 것과 똑같이 응답한다(#163).
		for (String email : List.of("admin@example.com", "super@example.com")) {
			postJson("/api/v1/app/auth/login", credentials(email, PASSWORD))
					.andExpect(status().isUnauthorized())
					.andExpect(jsonPath("$.code").value("LOGIN_FAILED"))
					.andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
		}
		postJson("/api/v1/app/auth/login", credentials("admin@example.com", "wrong-pass-1234"))
				.andExpect(status().isUnauthorized());

		var attempts = jdbcTemplate.queryForList("""
				select actor_member_id, response_status, summary, details from admin_audit_log
				where action = 'LOGIN' order by id
				""");
		assertThat(attempts).hasSize(3).allSatisfy(row -> {
			assertThat(row.get("ACTOR_MEMBER_ID")).isNull();
			assertThat(row.get("RESPONSE_STATUS")).isEqualTo(401);
			assertThat(row.get("SUMMARY")).isEqualTo("관리자 계정 앱 로그인 시도(거절)");
		});
		assertThat((String) attempts.get(1).get("DETAILS")).contains("super@example.com");

		// 일반 회원의 로그인 실패는 관리자 감사 로그에 남기지 않는다.
		insertMember("member@example.com", "홍길동", "USER");
		postJson("/api/v1/auth/login", credentials("member@example.com", "wrong-pass-1234"))
				.andExpect(status().isUnauthorized());
		postJson("/api/v1/auth/login", credentials("member@example.com", PASSWORD)).andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForObject("select count(*) from admin_audit_log", Long.class)).isEqualTo(3);

		adminLogin("admin@example.com", PASSWORD).andExpect(status().isOk());
	}

	@Test
	@WithAnonymousUser
	void 설정된_초기_관리자_계정은_없을_때만_만들고_기존_계정은_건드리지_않는다() throws Exception {
		insertMember("existing@example.com", "기존회원", "USER");
		long existingAdminId = insertMember("existing-admin@example.com", "기존 관리자", "ADMIN");
		refreshTokenService.issue(existingAdminId, 0, RefreshTokenService.newFamilyId());

		AdminAccountInitializer initializer = new AdminAccountInitializer(
				new AdminBootstrapProperties("Boot@Example.com", PASSWORD), memberRepository, passwordEncoder,
				refreshTokenService);
		initializer.run(null);
		initializer.run(null);
		new AdminAccountInitializer(new AdminBootstrapProperties("existing@example.com", "another-pass-1234"),
				memberRepository, passwordEncoder, refreshTokenService).run(null);
		new AdminAccountInitializer(new AdminBootstrapProperties("", ""), memberRepository, passwordEncoder,
				refreshTokenService).run(null);

		new AdminAccountInitializer(new AdminBootstrapProperties("existing-admin@example.com", PASSWORD),
				memberRepository, passwordEncoder, refreshTokenService).run(null);

		assertThat(jdbcTemplate.queryForObject("select count(*) from member", Long.class)).isEqualTo(3);
		assertThat(roleOf("boot@example.com")).isEqualTo("SUPER_ADMIN");
		assertThat(roleOf("existing@example.com")).isEqualTo("USER");
		assertThat(roleOf("existing-admin@example.com")).isEqualTo("SUPER_ADMIN");
		assertThat(jdbcTemplate.queryForObject("select count(*) from refresh_token where member_id = ?", Long.class,
				existingAdminId)).isZero();
		adminLogin("boot@example.com", PASSWORD).andExpect(status().isOk());
		// 기존 회원의 비밀번호가 설정값으로 덮어써지지 않았다.
		adminLogin("existing@example.com", "another-pass-1234").andExpect(status().isUnauthorized());
	}

	@Test
	void 초기_관리자_이메일에_영문_외_문자가_있으면_기동을_멈춘다() {
		AdminAccountInitializer initializer = new AdminAccountInitializer(
				new AdminBootstrapProperties("ádmin@example.com", PASSWORD), memberRepository, passwordEncoder,
				refreshTokenService);

		assertThatThrownBy(() -> initializer.run(null)).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("ADMIN_EMAIL");
		assertThat(jdbcTemplate.queryForObject("select count(*) from member", Long.class)).isZero();
	}

	@Test
	void 최고관리자만_역할을_바꾸고_변경된_회원의_토큰을_폐기한다() throws Exception {
		long superAdminId = insertMember("super@example.com", "최고관리자", "SUPER_ADMIN");
		long otherSuperAdminId = insertMember("other-super@example.com", "다른 최고관리자", "SUPER_ADMIN");
		long memberId = insertMember("role-target@example.com", "대상 회원", "ADMIN");
		String accessToken = JsonPath.read(adminLogin("role-target@example.com", PASSWORD)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.accessToken");
		refreshTokenService.issue(memberId, 0, RefreshTokenService.newFamilyId());
		mockMvc.perform(patch("/api/v1/admin/users/{userId}/role", memberId).with(anonymous())
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"role":"USER"}
						"""))
				.andExpect(status().isUnauthorized());

		mockMvc.perform(patch("/api/v1/admin/users/{userId}/role", memberId).with(superAdmin(superAdminId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"role":"USER"}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.role").value("USER"));

		assertThat(roleOf("role-target@example.com")).isEqualTo("USER");
		assertThat(jdbcTemplate.queryForObject("select count(*) from refresh_token where member_id = ?", Long.class,
				memberId)).isZero();
		// 권한을 회수하면 이전 권한이 담긴 Access 토큰도 바로 쓸 수 없다.
		mockMvc.perform(get("/api/v1/admin/orders").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isUnauthorized());

		long adminId = insertMember("ordinary-admin@example.com", "관리자", "ADMIN");
		mockMvc.perform(patch("/api/v1/admin/users/{userId}/role", memberId).with(admin(adminId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"role":"USER"}
						"""))
				.andExpect(status().isForbidden());
		// 자기 권한 변경은 잘못된 요청(400)이다(4-1).
		mockMvc.perform(patch("/api/v1/admin/users/{userId}/role", superAdminId).with(superAdmin(superAdminId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"role":"USER"}
						"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("SELF_ROLE_CHANGE_NOT_ALLOWED"));
		assertThat(roleOf("super@example.com")).isEqualTo("SUPER_ADMIN");
		mockMvc.perform(patch("/api/v1/admin/users/{userId}/role", otherSuperAdminId).with(superAdmin(superAdminId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"role":"USER"}
						"""))
				.andExpect(status().isForbidden());
		assertThat(roleOf("other-super@example.com")).isEqualTo("SUPER_ADMIN");
		mockMvc.perform(patch("/api/v1/admin/users/{userId}/role", memberId).with(superAdmin(superAdminId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"role":"SUPER_ADMIN"}
						"""))
				.andExpect(status().isBadRequest());

		entityManager.flush();
		assertThat(jdbcTemplate.queryForList("""
				select concat(action, ':', response_status) from admin_audit_log
				where actor_member_id = ? and target_type = 'users' and target_id in (?, ?, ?)
				order by id
				""", String.class, superAdminId, String.valueOf(memberId), String.valueOf(superAdminId),
				String.valueOf(otherSuperAdminId)))
				// 바꾼 역할(200)과 권한 없는 시도(403, 다른 최고 관리자 대상)는 남고, 입력 오류(자기 자신 대상·SUPER_ADMIN 지정 400)는
				// 다른 관리자 API처럼 남지 않는다(감사 로그 정책은 바꾸지 않았다).
				.containsExactly("PATCH:200", "PATCH:403");
		// 일반 관리자의 역할 변경 시도(403)도 그 관리자를 actor로 남는다.
		assertThat(jdbcTemplate.queryForList("""
				select concat(action, ':', response_status) from admin_audit_log
				where actor_member_id = ? and target_type = 'users' and target_id = ?
				""", String.class, adminId, String.valueOf(memberId))).containsExactly("PATCH:403");

		jdbcTemplate.update("update member set status = 'SUSPENDED' where id = ?", memberId);
		entityManager.clear();
		mockMvc.perform(patch("/api/v1/admin/users/{userId}/role", memberId).with(superAdmin(superAdminId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"role":"ADMIN"}
						"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
		jdbcTemplate.update("update member set status = 'WITHDRAWN' where id = ?", memberId);
		entityManager.clear();
		mockMvc.perform(patch("/api/v1/admin/users/{userId}/role", memberId).with(superAdmin(superAdminId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"role":"USER"}
						"""))
				.andExpect(status().isForbidden());
	}

	// ───────── 회원 ─────────

	@Test
	void 회원을_검색하고_상세에서_연락처와_주문_이력을_본다() throws Exception {
		long hongId = insertMember("hong@example.com", "홍길동", "USER");
		insertMember("kim@example.com", "김철수", "USER");
		insertOrder("ORD-HONG-1", hongId, "PAID", 50000, LocalDateTime.now());

		mockMvc.perform(get("/api/v1/admin/users"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(2))
				.andExpect(jsonPath("$.data.content[0].phone").doesNotExist())
				.andExpect(content().string(not(containsString("password"))));
		mockMvc.perform(get("/api/v1/admin/users").param("keyword", "hong"))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].name").value("홍길동"));
		mockMvc.perform(get("/api/v1/admin/users").param("keyword", "철수"))
				.andExpect(jsonPath("$.data.totalElements").value(1));

		mockMvc.perform(get("/api/v1/admin/users/{id}", hongId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.phone").value("01012345678"))
				.andExpect(jsonPath("$.data.recentOrders.length()").value(1))
				.andExpect(jsonPath("$.data.recentOrders[0].orderNo").value("ORD-HONG-1"))
				.andExpect(content().string(not(containsString("password"))));
		mockMvc.perform(get("/api/v1/admin/users/{id}", 999_999))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
	}

	@Test
	void 회원_ID가_정확히_같으면_찾고_일부만_같으면_찾지_않는다() throws Exception {
		long hongId = insertMember("hong@example.com", "홍길동", "USER");
		insertMember("kim@example.com", "김철수", "USER");

		mockMvc.perform(get("/api/v1/admin/users").param("keyword", " " + hongId + " "))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].id").value(hongId));
		// 앞뒤에 숫자가 더 붙거나 회원 ID 범위를 넘는 숫자는 다른 회원을 찾지 않는다.
		for (String keyword : new String[] { hongId + "00", "9".repeat(19), "9".repeat(40) }) {
			mockMvc.perform(get("/api/v1/admin/users").param("keyword", keyword))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.data.totalElements").value(0));
		}
		// 다른 조건과는 함께 맞아야 한다.
		mockMvc.perform(get("/api/v1/admin/users").param("keyword", "" + hongId).param("status", "SUSPENDED"))
				.andExpect(jsonPath("$.data.totalElements").value(0));
	}

	@Test
	void 회원_검색어의_퍼센트와_밑줄은_글자_그대로_찾고_이메일은_대소문자를_가리지_않는다() throws Exception {
		insertMember("hong@example.com", "홍길동", "USER");
		insertMember("a_b@example.com", "밑줄", "USER");
		insertMember("axb@example.com", "엑스", "USER");

		mockMvc.perform(get("/api/v1/admin/users").param("keyword", "_"))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].email").value("a_b@example.com"));
		mockMvc.perform(get("/api/v1/admin/users").param("keyword", "a_b"))
				.andExpect(jsonPath("$.data.totalElements").value(1));
		mockMvc.perform(get("/api/v1/admin/users").param("keyword", "%"))
				.andExpect(jsonPath("$.data.totalElements").value(0));
		mockMvc.perform(get("/api/v1/admin/users").param("keyword", "\\"))
				.andExpect(jsonPath("$.data.totalElements").value(0));
		// 이메일은 소문자로 저장하므로 대문자로 찾아도 나온다.
		mockMvc.perform(get("/api/v1/admin/users").param("keyword", "HONG@"))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].name").value("홍길동"));
	}

	@Test
	void 관리자_변경을_기록하고_최고관리자만_감사로그를_조회한다() throws Exception {
		long superAdminId = insertMember("audit-super@example.com", "최고관리자", "SUPER_ADMIN");
		long adminId = insertMember("audit-admin@example.com", "관리자", "ADMIN");

		mockMvc.perform(put("/api/v1/admin/contents/terms").with(superAdmin(superAdminId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"title":"이용약관","body":"서비스 이용 약관"}
						"""))
			.andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForObject("select count(*) from admin_audit_log where actor_member_id = ?",
				Long.class, superAdminId)).isEqualTo(1L);
		assertThat(jdbcTemplate.queryForObject("select target_type from admin_audit_log where actor_member_id = ?",
				String.class, superAdminId)).isEqualTo("contents");
		assertThat(jdbcTemplate.queryForObject("select target_id from admin_audit_log where actor_member_id = ?",
				String.class, superAdminId)).isEqualTo("terms");
		// 무엇으로 바꿨는지(요청 본문)도 남긴다.
		assertThat(jdbcTemplate.queryForObject("select details from admin_audit_log where actor_member_id = ?",
				String.class, superAdminId)).isEqualTo("{\"title\":\"이용약관\",\"body\":\"서비스 이용 약관\"}");

		mockMvc.perform(get("/api/v1/admin/audit-logs").with(admin(adminId)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/admin/audit-logs").param("kind", "CHANGE").with(superAdmin(superAdminId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].details").value(Matchers.containsString("서비스 이용 약관")));
		// 권한이 없어 거절된 감사 로그 조회 시도도 조회 기록으로 남는다(#138).
		mockMvc.perform(get("/api/v1/admin/audit-logs").param("kind", "READ")
				.param("actorMemberId", String.valueOf(adminId)).with(superAdmin(superAdminId)))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].actorMemberId").value(adminId))
				// 조회 조건이 없으면 null이 아니라 빈 문자열이다. null이면 관리자 화면이 목록 전체를 거절한다(#307).
				.andExpect(jsonPath("$.data.content[0].details").value(""))
				.andExpect(jsonPath("$.data.content[0].responseStatus").value(403));
	}

	@Test
	void 개인정보가_보이는_관리자_조회는_누가_어떤_대상을_어떤_조건으로_봤는지_남기고_응답은_남기지_않는다() throws Exception {
		long adminId = insertMember("reader-admin@example.com", "관리자", "ADMIN");
		long memberId = insertMember("hong-read@example.com", "홍길동", "USER");

		mockMvc.perform(get("/api/v1/admin/users").param("keyword", "hong").param("page", "0").with(admin(adminId)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/admin/users/{userId}", memberId).with(admin(adminId)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/admin/orders").param("status", "PAID").with(admin(adminId)))
				.andExpect(status().isOk());
		// 개인정보가 없는 조회(상품·대시보드)는 남기지 않는다.
		mockMvc.perform(get("/api/v1/admin/products").with(admin(adminId))).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/admin/dashboard").with(admin(adminId))).andExpect(status().isOk());

		List<Map<String, Object>> reads = jdbcTemplate.queryForList("""
				select action, target_type, target_id, details from admin_audit_log
				where actor_member_id = ? order by id
				""", adminId);
		assertThat(reads).extracting(row -> row.get("ACTION") + " " + row.get("TARGET_TYPE") + "/" + row.get("TARGET_ID")
				+ " " + row.get("DETAILS"))
				.containsExactly("GET users/null {\"keyword\":\"hong\",\"page\":\"0\"}",
						"GET users/" + memberId + " null",
						"GET orders/null {\"status\":\"PAID\"}");
		// 응답 본문(이름·연락처 등 개인정보)은 남기지 않는다.
		assertThat(reads).allSatisfy(row -> assertThat(String.valueOf(row.get("DETAILS")))
				.doesNotContain("홍길동", "01012345678"));
	}

	@Test
	void 감사_로그는_경로_패턴으로_대상을_정하고_권한이_없어_거절된_시도도_남긴다() throws Exception {
		long superAdminId = insertMember("target-super@example.com", "최고관리자", "SUPER_ADMIN");
		long adminId = insertMember("target-admin@example.com", "관리자", "ADMIN");
		long memberId = insertMember("target-member@example.com", "회원", "USER");
		long skuId = insertSku();
		long productId = jdbcTemplate.queryForObject("select product_id from product_sku where id = ?", Long.class, skuId);

		byte[] png = com.example.shopping.support.TestImages.png();
		mockMvc.perform(multipart("/api/v1/uploads").file(new MockMultipartFile("file", "a.png", "image/png", png))
				.with(admin(adminId)))
				.andExpect(status().isOk());
		mockMvc.perform(post(stockAdjustmentUrl(productId, skuId)).with(admin(adminId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"delta":5,"reason":"입고"}
						"""))
				.andExpect(status().isOk());
		// 최고 관리자 전용 기능을 시도해 거절된 기록은 남기고, 입력 오류는 남기지 않는다.
		mockMvc.perform(patch("/api/v1/admin/users/{userId}/role", memberId).with(admin(adminId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"role":"ADMIN"}
						"""))
				.andExpect(status().isForbidden());
		mockMvc.perform(post(stockAdjustmentUrl(productId, skuId)).with(admin(adminId))
				.contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest());

		assertThat(jdbcTemplate.queryForList("""
				select target_type, target_id, response_status from admin_audit_log
				where actor_member_id = ? order by id
				""", adminId))
				.extracting(row -> row.get("target_type") + "/" + row.get("target_id") + "/" + row.get("response_status"))
				.containsExactly("uploads/null/200", "skus/" + skuId + "/200", "users/" + memberId + "/403");

		// 날짜만 보내면 toDate는 그날 끝까지 포함한다.
		jdbcTemplate.update("update admin_audit_log set created_at = ? where actor_member_id = ? and target_type = 'uploads'",
				LocalDateTime.of(2026, 10, 1, 23, 30), adminId);
		mockMvc.perform(get("/api/v1/admin/audit-logs").with(superAdmin(superAdminId))
				.param("actorMemberId", String.valueOf(adminId)).param("targetType", "uploads")
				.param("fromDate", "2026-10-01").param("toDate", "2026-10-01"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1));
		mockMvc.perform(get("/api/v1/admin/audit-logs").with(superAdmin(superAdminId))
				.param("actorMemberId", String.valueOf(adminId)).param("targetType", "uploads")
				.param("fromDate", "2026-10-02T00:00:00"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(0));
		mockMvc.perform(get("/api/v1/admin/audit-logs").with(superAdmin(superAdminId)).param("fromDate", "2026-13-01"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void 관리자가_회원_계정을_정지하고_해제한다() throws Exception {
		long adminId = insertMember("status-admin@example.com", "운영자", "ADMIN");
		long memberId = insertMember("status-target@example.com", "대상", "USER");
		refreshTokenService.issue(memberId, 0, RefreshTokenService.newFamilyId());

		mockMvc.perform(patch("/api/v1/admin/users/{userId}/status", memberId).with(admin(adminId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"status":"SUSPENDED","reason":"비정상 주문 반복"}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("SUSPENDED"))
				.andExpect(jsonPath("$.data.suspensionReason").value("비정상 주문 반복"));
		assertThat(jdbcTemplate.queryForObject("select count(*) from refresh_token where member_id = ?", Long.class,
				memberId)).isZero();

		mockMvc.perform(patch("/api/v1/admin/users/{userId}/status", memberId).with(admin(adminId))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"status":"ACTIVE"}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("ACTIVE"))
				.andExpect(jsonPath("$.data.suspensionReason").doesNotExist());
	}

	// ───────── 카테고리 ─────────

	@Test
	void 카테고리를_등록_수정하고_상위를_숨기면_하위도_고객_목록에서_빠진다() throws Exception {
		long parentId = idOf(postJson("/api/v1/admin/categories", """
				{"name":"안전용품","slug":"safety","description":"작업자의 안전을 위해","iconKey":"hard-hat",
				 "sortOrder":1}
				""").andExpect(status().isCreated()));
		postJson("/api/v1/admin/categories", """
				{"name":"안전모","slug":"head-protection","parentId":%d}
				""".formatted(parentId))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.parentId").value(parentId))
				.andExpect(jsonPath("$.data.slug").value("head-protection"))
				.andExpect(jsonPath("$.data.active").value(true));
		mockMvc.perform(get("/api/v1/categories"))
				.andExpect(jsonPath("$.data.length()").value(2))
				// 순서(sortOrder)가 0인 하위 카테고리가 앞에 온다.
				.andExpect(jsonPath("$.data[1].slug").value("safety"))
				.andExpect(jsonPath("$.data[1].description").value("작업자의 안전을 위해"))
				.andExpect(jsonPath("$.data[1].iconKey").value("hard-hat"));

		patchJson("/api/v1/admin/categories/" + parentId, """
				{"name":"안전 용품","slug":"safety-supplies","iconKey":"","active":false}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.name").value("안전 용품"))
				.andExpect(jsonPath("$.data.slug").value("safety-supplies"))
				.andExpect(jsonPath("$.data.description").value("작업자의 안전을 위해"))
				.andExpect(jsonPath("$.data.iconKey").doesNotExist())
				.andExpect(jsonPath("$.data.sortOrder").value(1))
				.andExpect(jsonPath("$.data.active").value(false));

		mockMvc.perform(get("/api/v1/admin/categories")).andExpect(jsonPath("$.data.length()").value(2));
		mockMvc.perform(get("/api/v1/categories")).andExpect(jsonPath("$.data.length()").value(0));
	}

	@Test
	void 카테고리_주소_이름은_필수이고_다른_카테고리와_겹칠_수_없다() throws Exception {
		long helmetId = idOf(postJson("/api/v1/admin/categories", """
				{"name":"안전모","slug":"head-protection"}
				""").andExpect(status().isCreated()));
		long goggleId = idOf(postJson("/api/v1/admin/categories", """
				{"name":"보안경","slug":"eye-protection"}
				""").andExpect(status().isCreated()));

		postJson("/api/v1/admin/categories", """
				{"name":"주소 없음"}
				""").andExpect(status().isBadRequest());
		postJson("/api/v1/admin/categories", """
				{"name":"대문자","slug":"Head Protection"}
				""").andExpect(status().isBadRequest());
		postJson("/api/v1/admin/categories", """
				{"name":"안전모 2","slug":"head-protection"}
				""")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CATEGORY_SLUG_EXISTS"));
		patchJson("/api/v1/admin/categories/" + goggleId, """
				{"slug":"head-protection"}
				""")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CATEGORY_SLUG_EXISTS"));
		// 자기 자신의 주소 이름을 그대로 보내는 것은 괜찮다.
		patchJson("/api/v1/admin/categories/" + helmetId, """
				{"slug":"head-protection","name":"산업용 안전모"}
				""").andExpect(status().isOk());
	}

	@Test
	void 하위_카테고리나_상품이_있는_카테고리는_삭제할_수_없다() throws Exception {
		long parentId = idOf(postJson("/api/v1/admin/categories", """
				{"name":"안전용품","slug":"safety"}
				"""));
		long childId = idOf(postJson("/api/v1/admin/categories", """
				{"name":"안전모","slug":"head-protection","parentId":%d}
				""".formatted(parentId)));
		long productId = idOf(postJson("/api/v1/admin/products", """
				{"name":"산업용 안전모","basePrice":35000,"categoryId":%d,"status":"HIDDEN"}
				""".formatted(childId)));

		mockMvc.perform(delete("/api/v1/admin/categories/{id}", parentId))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CATEGORY_NOT_EMPTY"));
		mockMvc.perform(delete("/api/v1/admin/categories/{id}", childId))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CATEGORY_NOT_EMPTY"));

		// 상품을 삭제(소프트 삭제)하면 그 카테고리는 비어 있는 것으로 본다.
		mockMvc.perform(delete("/api/v1/admin/products/{id}", productId)).andExpect(status().isOk());
		mockMvc.perform(delete("/api/v1/admin/categories/{id}", childId)).andExpect(status().isOk());
		mockMvc.perform(delete("/api/v1/admin/categories/{id}", parentId)).andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/admin/categories")).andExpect(jsonPath("$.data.length()").value(0));
		mockMvc.perform(delete("/api/v1/admin/categories/{id}", parentId))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
	}

	@Test
	void 카테고리_목록은_바로_속한_상품_수와_하위까지_합친_상품_수를_준다() throws Exception {
		long parentId = idOf(postJson("/api/v1/admin/categories", """
				{"name":"안전용품","slug":"safety"}
				""")
				.andExpect(jsonPath("$.data.productCount").value(0))
				.andExpect(jsonPath("$.data.totalProductCount").value(0)));
		long childId = idOf(postJson("/api/v1/admin/categories", """
				{"name":"안전모","slug":"head-protection","parentId":%d}
				""".formatted(parentId)));
		long grandchildId = idOf(postJson("/api/v1/admin/categories", """
				{"name":"턱끈","slug":"chin-strap","parentId":%d}
				""".formatted(childId)));
		postJson("/api/v1/admin/products", """
				{"name":"안전용품 세트","basePrice":50000,"categoryId":%d,"skus":[{"optionName":"기본","price":50000,"stock":5}]}
				""".formatted(parentId));
		postJson("/api/v1/admin/products", """
				{"name":"산업용 안전모","basePrice":35000,"categoryId":%d,"status":"HIDDEN"}
				""".formatted(childId));
		postJson("/api/v1/admin/products", """
				{"name":"품절 안전모","basePrice":30000,"categoryId":%d,"status":"SOLD_OUT",
				 "skus":[{"optionName":"기본","price":30000,"stock":0}]}
				""".formatted(childId));
		long deletedId = idOf(postJson("/api/v1/admin/products", """
				{"name":"단종 안전모","basePrice":20000,"categoryId":%d,"skus":[{"optionName":"기본","price":20000,"stock":5}]}
				""".formatted(childId)));
		postJson("/api/v1/admin/products", """
				{"name":"턱끈","basePrice":3000,"categoryId":%d,"skus":[{"optionName":"기본","price":3000,"stock":5}]}
				""".formatted(grandchildId));
		// 삭제한 상품은 세지 않는다(카테고리 삭제를 막는 기준과 같다).
		mockMvc.perform(delete("/api/v1/admin/products/{id}", deletedId)).andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/admin/categories"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data[?(@.id == %d)].productCount".formatted(parentId)).value(1))
				.andExpect(jsonPath("$.data[?(@.id == %d)].totalProductCount".formatted(parentId)).value(4))
				.andExpect(jsonPath("$.data[?(@.id == %d)].productCount".formatted(childId)).value(2))
				.andExpect(jsonPath("$.data[?(@.id == %d)].totalProductCount".formatted(childId)).value(3))
				.andExpect(jsonPath("$.data[?(@.id == %d)].productCount".formatted(grandchildId)).value(1))
				.andExpect(jsonPath("$.data[?(@.id == %d)].totalProductCount".formatted(grandchildId)).value(1));
		// 수정 응답도 같은 수를 준다.
		patchJson("/api/v1/admin/categories/" + childId, """
				{"name":"산업용 안전모"}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.productCount").value(2))
				.andExpect(jsonPath("$.data.totalProductCount").value(3));
	}

	// ───────── 상품 ─────────

	@Test
	void 금액_미표시로_등록한_상품은_관리자에게만_가격이_보인다() throws Exception {
		long productId = idOf(postJson("/api/v1/admin/products", """
				{"name":"산업용 안전모","description":"충격 흡수",
				 "basePrice":35000,"priceVisible":false,
				 "skus":[{"optionName":"흰색","price":35000,"stock":10},{"optionName":"노랑","price":36000,"stock":0}]}
				""")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.status").value("ON_SALE"))
				.andExpect(jsonPath("$.data.basePrice").value(35000))
				.andExpect(jsonPath("$.data.skus.length()").value(2))
				.andExpect(jsonPath("$.data.skus[0].stock").value(10)));

		mockMvc.perform(get("/api/v1/admin/products/{id}", productId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.basePrice").value(35000))
				.andExpect(jsonPath("$.data.skus[1].price").value(36000));
		mockMvc.perform(get("/api/v1/products/{id}", productId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.priceVisible").value(false))
				.andExpect(jsonPath("$.data.skus[1].soldOut").value(true))
				.andExpect(content().string(not(containsString("35000"))))
				.andExpect(content().string(not(containsString("36000"))));

		patchJson("/api/v1/admin/products/" + productId, """
				{"priceVisible":true}
				""").andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/products/{id}", productId))
				.andExpect(jsonPath("$.data.price").value(35000));
	}

	@Test
	void 금액_공개_여부를_보내지_않으면_등록도_수정도_공개로_저장한다() throws Exception {
		long created = idOf(postJson("/api/v1/admin/products", """
				{"name":"안전모","basePrice":35000,"skus":[{"optionName":"흰색","price":35000,"stock":10}]}
				""")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.priceVisible").value(true)));
		patchJson("/api/v1/admin/products/" + created, "{\"priceVisible\":false}")
				.andExpect(jsonPath("$.data.priceVisible").value(false));
		// 숨긴 상품도 값 없이 수정하면 다시 보인다(#313).
		patchJson("/api/v1/admin/products/" + created, "{\"name\":\"경량 안전모\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.priceVisible").value(true));
	}

	@Test
	void 상품을_수정하고_비공개로_바꾸거나_삭제하면_고객_화면에서_빠진다() throws Exception {
		String created = postJson("/api/v1/admin/products", """
				{"name":"산업용 안전모","description":"충격 흡수","basePrice":35000,
				 "skus":[{"optionName":"흰색","price":35000,"stock":10}]}
				""").andReturn().getResponse().getContentAsString();
		long productId = ((Number) JsonPath.read(created, "$.data.id")).longValue();
		long skuId = ((Number) JsonPath.read(created, "$.data.skus[0].id")).longValue();
		// 관리자가 화면을 연 뒤 주문이 들어와 현재 재고가 10 → 7로 줄어든 상태.
		jdbcTemplate.update("update product_sku set stock = 7, version = version + 1 where id = ?", skuId);
		entityManager.clear();

		patchJson("/api/v1/admin/products/" + productId, """
				{"name":"경량 안전모","status":"HIDDEN","description":""}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.name").value("경량 안전모"))
				.andExpect(jsonPath("$.data.status").value("HIDDEN"))
				.andExpect(jsonPath("$.data.description").value(""))
				.andExpect(jsonPath("$.data.basePrice").value(35000))
				.andExpect(jsonPath("$.data.skus.length()").value(1))
				.andExpect(jsonPath("$.data.skus[0].price").value(35000))
				.andExpect(jsonPath("$.data.skus[0].stock").value(7))
				.andExpect(jsonPath("$.data.skus[0].active").value(true));

		patchJson("/api/v1/admin/products/" + productId + "/skus/" + skuId, """
				{"optionName":"흰색","price":40000}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.skus[0].price").value(40000))
				.andExpect(jsonPath("$.data.skus[0].stock").value(7));
		postJson("/api/v1/admin/products/" + productId + "/skus", """
				{"optionName":"파랑","price":41000,"stock":3}
				""")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.skus.length()").value(2))
				.andExpect(jsonPath("$.data.skus[1].optionName").value("파랑"));

		mockMvc.perform(get("/api/v1/products/{id}", productId)).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/v1/admin/products"))
				.andExpect(jsonPath("$.data.totalElements").value(1));
		mockMvc.perform(get("/api/v1/admin/products").param("status", "ON_SALE"))
				.andExpect(jsonPath("$.data.totalElements").value(0));
		mockMvc.perform(get("/api/v1/admin/products").param("keyword", "경량"))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].basePrice").value(35000));

		mockMvc.perform(delete("/api/v1/admin/products/{id}", productId)).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/admin/products"))
				.andExpect(jsonPath("$.data.totalElements").value(0));
		mockMvc.perform(get("/api/v1/admin/products/{id}", productId)).andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/v1/admin/products/{id}", productId))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
	}

	/** null이면 관리자 화면이 저장된 상품을 실패로 알려 같은 상품을 다시 등록하게 된다(#307). */
	@Test
	void 설명_없이_등록한_상품의_관리자_응답은_설명이_빈_문자열이다() throws Exception {
		String created = mockMvc.perform(post("/api/v1/admin/products").contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"name":"설명 없는 장갑","basePrice":5000,"status":"HIDDEN"}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.description").value(""))
				.andReturn().getResponse().getContentAsString();
		long id = ((Number) JsonPath.read(created, "$.data.id")).longValue();
		mockMvc.perform(get("/api/v1/admin/products/{id}", id)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.description").value(""));
	}

	@Test
	void 관리자_상품_검색어의_퍼센트와_밑줄은_글자_그대로_찾는다() throws Exception {
		for (String name : List.of("안전모 A_1", "안전모 AB1", "50% 할인 장갑")) {
			postJson("/api/v1/admin/products", """
					{"name":"%s","basePrice":10000,"skus":[{"optionName":"기본","price":10000,"stock":1}]}
					""".formatted(name)).andExpect(status().isCreated());
		}

		mockMvc.perform(get("/api/v1/admin/products").param("keyword", "A_1"))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].name").value("안전모 A_1"));
		mockMvc.perform(get("/api/v1/admin/products").param("keyword", "%"))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].name").value("50% 할인 장갑"));
		mockMvc.perform(get("/api/v1/admin/products").param("keyword", "\\"))
				.andExpect(jsonPath("$.data.totalElements").value(0));
	}

	@Test
	void 고객에게_노출되는_상품에는_옵션이_필요하다() throws Exception {
		postJson("/api/v1/admin/products", """
				{"name":"옵션 없는 판매 상품","basePrice":5000}
				""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		String hidden = postJson("/api/v1/admin/products", """
				{"name":"옵션 준비 중 상품","basePrice":5000,"status":"HIDDEN"}
				""").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		long productId = ((Number) JsonPath.read(hidden, "$.data.id")).longValue();

		patchJson("/api/v1/admin/products/" + productId, """
				{"status":"ON_SALE"}
				""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	void 재고를_조정하면_현재_재고에_더해지고_그사이_주문으로_줄어든_재고를_덮어쓰지_않는다() throws Exception {
		String created = postJson("/api/v1/admin/products", """
				{"name":"산업용 안전모","basePrice":30000,
				 "skus":[{"optionName":"흰색","price":30000,"stock":10},{"optionName":"노랑","price":30000,"stock":0}]}
				""").andReturn().getResponse().getContentAsString();
		long productId = ((Number) JsonPath.read(created, "$.data.id")).longValue();
		long whiteSku = ((Number) JsonPath.read(created, "$.data.skus[0].id")).longValue();
		long yellowSku = ((Number) JsonPath.read(created, "$.data.skus[1].id")).longValue();

		postJson(stockAdjustmentUrl(productId, yellowSku), """
				{"delta":5,"reason":"입고"}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.skus[0].stock").value(10))
				.andExpect(jsonPath("$.data.skus[1].stock").value(5));

		// 관리자가 화면을 띄워 둔 사이 주문이 들어와 흰색 재고가 10 → 7로 줄어든 상황
		jdbcTemplate.update("update product_sku set stock = 7, version = version + 1 where id = ?", whiteSku);

		postJson(stockAdjustmentUrl(productId, whiteSku), """
				{"delta":5}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.skus[0].stock").value(12));
		// 파손·분실은 음수로 줄인다. 현재 재고보다 많이 줄일 수는 없다.
		postJson(stockAdjustmentUrl(productId, whiteSku), """
				{"delta":-3,"reason":"파손"}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.skus[0].stock").value(9));
		postJson(stockAdjustmentUrl(productId, whiteSku), """
				{"delta":-10}
				""")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("OUT_OF_STOCK"));
		mockMvc.perform(get("/api/v1/admin/products/{id}", productId))
				.andExpect(jsonPath("$.data.skus[0].stock").value(9))
				.andExpect(jsonPath("$.data.skus[1].stock").value(5));
		// 품절이던 옵션은 재고가 들어오면 고객 화면에서 품절이 풀린다.
		mockMvc.perform(get("/api/v1/products/{id}", productId))
				.andExpect(jsonPath("$.data.skus[1].soldOut").value(false));
	}

	@Test
	void 잘못된_재고_조정_요청은_거부한다() throws Exception {
		String first = postJson("/api/v1/admin/products", """
				{"name":"안전모","basePrice":30000,"skus":[{"optionName":"흰색","price":30000,"stock":10}]}
				""").andReturn().getResponse().getContentAsString();
		String second = postJson("/api/v1/admin/products", """
				{"name":"안전화","basePrice":50000,"skus":[{"optionName":"260","price":50000,"stock":10}]}
				""").andReturn().getResponse().getContentAsString();
		long productId = ((Number) JsonPath.read(first, "$.data.id")).longValue();
		long skuId = ((Number) JsonPath.read(first, "$.data.skus[0].id")).longValue();
		long otherProductSku = ((Number) JsonPath.read(second, "$.data.skus[0].id")).longValue();

		for (String body : new String[] { "{\"delta\":0}", "{\"delta\":1000001}", "{\"delta\":-1000001}", "{}" }) {
			postJson(stockAdjustmentUrl(productId, skuId), body)
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		}
		// 다른 상품의 옵션, 없는 상품
		postJson(stockAdjustmentUrl(productId, otherProductSku), "{\"delta\":1}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SKU_NOT_FOUND"));
		postJson(stockAdjustmentUrl(999_999, skuId), "{\"delta\":1}")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));

		// 재고 상한(10억 개)을 넘는 조정은 받지 않고 재고도 그대로 둔다.
		jdbcTemplate.update("update product_sku set stock = 999999999 where id = ?", skuId);
		postJson(stockAdjustmentUrl(productId, skuId), "{\"delta\":2}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("STOCK_LIMIT_EXCEEDED"));
		assertThat(jdbcTemplate.queryForObject("select stock from product_sku where id = ?", Integer.class, skuId))
				.isEqualTo(999_999_999);
		postJson(stockAdjustmentUrl(productId, skuId), "{\"delta\":1}").andExpect(status().isOk());

		// 삭제된 상품의 재고는 조정할 수 없다.
		mockMvc.perform(delete("/api/v1/admin/products/{id}", productId)).andExpect(status().isOk());
		postJson(stockAdjustmentUrl(productId, skuId), "{\"delta\":1}").andExpect(status().isNotFound());
	}

	@Test
	void 잘못된_상품_요청은_거부한다() throws Exception {
		postJson("/api/v1/admin/products", """
				{"basePrice":1000}
				""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[0].field").value("name"));
		postJson("/api/v1/admin/products", """
				{"name":"안전모","basePrice":-1}
				""").andExpect(status().isBadRequest());
		postJson("/api/v1/admin/products", """
				{"name":"안전모","basePrice":1000,"status":"DELETED"}
				""").andExpect(status().isBadRequest());
		postJson("/api/v1/admin/products", """
				{"name":"안전모","basePrice":1000,"skus":[{"optionName":"흰색","price":1000,"stock":-1}]}
				""").andExpect(status().isBadRequest());
		postJson("/api/v1/admin/products", """
				{"name":"안전모","basePrice":1000,"categoryId":999999}
				""")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));

		long productId = idOf(postJson("/api/v1/admin/products", """
				{"name":"안전모","basePrice":1000,"status":"HIDDEN"}
				"""));
		patchJson("/api/v1/admin/products/" + productId + "/skus/999999", """
				{"optionName":"흰색","price":1000}
				""")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SKU_NOT_FOUND"));
		patchJson("/api/v1/admin/products/" + productId, """
				{"name":"   "}
				""").andExpect(status().isBadRequest());
	}

	@Test
	void 잘못된_검색_조건은_500이_아니라_400을_돌려준다() throws Exception {
		mockMvc.perform(get("/api/v1/admin/products").param("status", "DELETED")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/admin/products").param("status", "WRONG")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/admin/products").param("sort", "nope,asc")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/admin/products/abc"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		mockMvc.perform(get("/api/v1/products/abc")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/products").param("sort", "nope,asc")).andExpect(status().isBadRequest());

		// 응답에 싣지 않는 컬럼으로는 정렬할 수 없다.
		mockMvc.perform(get("/api/v1/admin/users").param("sort", "passwordHash")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/admin/orders").param("sort", "nope")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/admin/inquiries").param("sort", "nope")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/admin/quotes").param("sort", "nope")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/admin/notices").param("sort", "title")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/notices").param("sort", "title")).andExpect(status().isBadRequest());

		// 허용된 기준은 그대로 동작한다.
		mockMvc.perform(get("/api/v1/admin/products").param("sort", "basePrice,desc")).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/admin/users").param("sort", "createdAt,desc")).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/admin/orders").param("sort", "totalAmount,desc")).andExpect(status().isOk());
	}

	// ───────── 주문 ─────────

	@Test
	void 주문을_조건별로_찾고_배송_단계를_순서대로_진행한다() throws Exception {
		long memberId = insertMember("buyer@example.com", "구매자", "USER");
		long paidId = insertOrder("ORD-0001", memberId, "PAID", 50000, LocalDateTime.now());
		insertOrder("ORD-0002", memberId, "PENDING", 10000, null);
		jdbcTemplate.update("""
				insert into order_item (order_id, sku_id, product_name, option_name, order_price, quantity, status)
				values (?, ?, '산업용 안전모', '흰색', 25000, 2, 'ORDERED')
				""", paidId, insertSku());
		jdbcTemplate.update("""
				insert into payment (order_id, payment_key, method, status, approved_amount, balance_amount,
				                     created_at, updated_at)
				values (?, 'pay-key-1', 'CARD', 'DONE', 50000, 50000, now(), now())
				""", paidId);

		mockMvc.perform(get("/api/v1/admin/orders")).andExpect(jsonPath("$.data.totalElements").value(2));
		mockMvc.perform(get("/api/v1/admin/orders").param("status", "PAID"))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].orderNo").value("ORD-0001"));
		// 주문번호는 전체나 앞부분으로 찾는다. 중간 일부로는 찾지 않는다(주문번호 인덱스를 쓰기 위해).
		mockMvc.perform(get("/api/v1/admin/orders").param("orderNo", "ORD-0002"))
				.andExpect(jsonPath("$.data.totalElements").value(1));
		mockMvc.perform(get("/api/v1/admin/orders").param("orderNo", "ORD-000"))
				.andExpect(jsonPath("$.data.totalElements").value(2));
		mockMvc.perform(get("/api/v1/admin/orders").param("orderNo", "0002"))
				.andExpect(jsonPath("$.data.totalElements").value(0));
		mockMvc.perform(get("/api/v1/admin/orders").param("orderNo", "ORD_0002"))
				.andExpect(jsonPath("$.data.totalElements").value(0));
		mockMvc.perform(get("/api/v1/admin/orders").param("memberId", String.valueOf(memberId)))
				.andExpect(jsonPath("$.data.totalElements").value(2));
		mockMvc.perform(get("/api/v1/admin/orders").param("memberId", "999999"))
				.andExpect(jsonPath("$.data.totalElements").value(0));

		mockMvc.perform(get("/api/v1/admin/orders/{id}", paidId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalAmount").value(50000))
				.andExpect(jsonPath("$.data.shippingAddress.recipient").value("홍길동"))
				.andExpect(jsonPath("$.data.items.length()").value(1))
				.andExpect(jsonPath("$.data.items[0].productName").value("산업용 안전모"))
				.andExpect(jsonPath("$.data.items[0].quantity").value(2))
				.andExpect(jsonPath("$.data.payment.method").value("CARD"))
				.andExpect(content().string(not(containsString("pay-key-1"))));

		patchJson("/api/v1/admin/orders/" + paidId, """
				{"status":"PREPARING"}
				""").andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PREPARING"));
		patchJson("/api/v1/admin/orders/" + paidId, """
				{"status":"SHIPPED","courier":"한진택배","trackingNumber":"1234567890"}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("SHIPPED"))
				.andExpect(jsonPath("$.data.courier").value("한진택배"))
				.andExpect(jsonPath("$.data.trackingNumber").value("1234567890"));
		patchJson("/api/v1/admin/orders/" + paidId, """
				{"status":"DELIVERED"}
				""").andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("DELIVERED"));
		mockMvc.perform(get("/api/v1/admin/orders").param("status", "DELIVERED"))
				.andExpect(jsonPath("$.data.totalElements").value(1));
	}

	@Test
	void 허용되지_않는_주문_상태_변경과_송장_등록은_409로_거부한다() throws Exception {
		long memberId = insertMember("buyer@example.com", "구매자", "USER");
		long paidId = insertOrder("ORD-0001", memberId, "PAID", 50000, LocalDateTime.now());
		long pendingId = insertOrder("ORD-0002", memberId, "PENDING", 10000, null);

		// 단계 건너뛰기
		patchJson("/api/v1/admin/orders/" + paidId, """
				{"status":"SHIPPED"}
				""").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_ORDER_STATUS"));
		// 취소·결제완료는 관리자가 직접 지정할 수 없다
		patchJson("/api/v1/admin/orders/" + paidId, """
				{"status":"CANCELED"}
				""").andExpect(status().isConflict());
		patchJson("/api/v1/admin/orders/" + pendingId, """
				{"status":"PAID"}
				""").andExpect(status().isConflict());
		// 결제 전 주문
		patchJson("/api/v1/admin/orders/" + pendingId, """
				{"status":"PREPARING"}
				""").andExpect(status().isConflict());
		patchJson("/api/v1/admin/orders/" + pendingId, """
				{"trackingNumber":"1234567890"}
				""").andExpect(status().isConflict());

		mockMvc.perform(get("/api/v1/admin/orders/{id}", paidId)).andExpect(jsonPath("$.data.status").value("PAID"));
		mockMvc.perform(get("/api/v1/admin/orders/{id}", 999_999))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
	}

	// ───────── 고정 콘텐츠·고객지원 ─────────

	@Test
	void 고정_콘텐츠를_등록하고_수정해_관리자와_고객에게_제공한다() throws Exception {
		mockMvc.perform(get("/api/v1/admin/contents/terms"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("CONTENT_NOT_FOUND"));

		mockMvc.perform(put("/api/v1/admin/contents/terms").contentType(MediaType.APPLICATION_JSON).content("""
				{"title":"이용약관","body":"제1조. 서비스 이용 조건"}
				"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.code").value("terms"))
				.andExpect(jsonPath("$.data.body").value("제1조. 서비스 이용 조건"));
		mockMvc.perform(get("/api/v1/contents/terms"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.title").value("이용약관"));

		mockMvc.perform(put("/api/v1/admin/contents/terms").contentType(MediaType.APPLICATION_JSON).content("""
				{"title":"이용약관 개정","body":"2026년 개정 내용"}
				"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.title").value("이용약관 개정"));
		mockMvc.perform(get("/api/v1/admin/contents"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(1));
		mockMvc.perform(get("/api/v1/contents/terms"))
				.andExpect(jsonPath("$.data.body").value("2026년 개정 내용"));

		mockMvc.perform(put("/api/v1/admin/contents/terms").contentType(MediaType.APPLICATION_JSON).content("""
				{"title":"잘못된 문서","body":"<script>alert(1)</script>"}
				"""))
				.andExpect(status().isBadRequest());
		mockMvc.perform(put("/api/v1/admin/contents/unknown").contentType(MediaType.APPLICATION_JSON).content("""
				{"title":"알 수 없는 코드","body":"내용"}
				"""))
				.andExpect(status().isBadRequest());
		// 등록하지 않은 콘텐츠도 고객 API는 404 대신 같은 모양의 빈 값을 준다(3-4).
		mockMvc.perform(get("/api/v1/contents/company"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.code").value("company"))
				.andExpect(jsonPath("$.data.title").value(""))
				.andExpect(jsonPath("$.data.body").value(""));
	}

	@Test
	void 공지를_비공개로_등록했다가_공개로_바꾸고_삭제한다() throws Exception {
		long noticeId = idOf(postJson("/api/v1/admin/notices", """
				{"title":"시스템 점검 안내","content":"점검 내용","visible":false}
				""")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.pinned").value(false))
				.andExpect(jsonPath("$.data.visible").value(false)));

		mockMvc.perform(get("/api/v1/admin/notices"))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].content").value("점검 내용"));
		mockMvc.perform(get("/api/v1/notices")).andExpect(jsonPath("$.data.totalElements").value(0));
		mockMvc.perform(get("/api/v1/notices/{id}", noticeId)).andExpect(status().isNotFound());

		patchJson("/api/v1/admin/notices/" + noticeId, """
				{"visible":true,"pinned":true}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.title").value("시스템 점검 안내"))
				.andExpect(jsonPath("$.data.visible").value(true));
		mockMvc.perform(get("/api/v1/notices"))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].pinned").value(true));

		postJson("/api/v1/admin/notices", """
				{"title":"제목만"}
				""").andExpect(status().isBadRequest());

		mockMvc.perform(delete("/api/v1/admin/notices/{id}", noticeId)).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/admin/notices")).andExpect(jsonPath("$.data.totalElements").value(0));
		mockMvc.perform(delete("/api/v1/admin/notices/{id}", noticeId))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOTICE_NOT_FOUND"));
	}

	@Test
	void FAQ를_등록_수정_삭제하면_고객용_목록에_반영된다() throws Exception {
		long faqId = idOf(postJson("/api/v1/admin/faqs", """
				{"category":"배송","question":"언제 도착하나요?","answer":"2~3일 걸립니다.","sortOrder":2}
				""").andExpect(status().isCreated()));
		mockMvc.perform(get("/api/v1/faqs"))
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].sortOrder").value(2));

		patchJson("/api/v1/admin/faqs/" + faqId, """
				{"answer":"3~5일 걸립니다."}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.question").value("언제 도착하나요?"))
				.andExpect(jsonPath("$.data.answer").value("3~5일 걸립니다."));
		patchJson("/api/v1/admin/faqs/" + faqId, """
				{"question":"   "}
				""").andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/v1/faqs")).andExpect(jsonPath("$.data[0].answer").value("3~5일 걸립니다."));

		mockMvc.perform(delete("/api/v1/admin/faqs/{id}", faqId)).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/faqs")).andExpect(jsonPath("$.data.length()").value(0));
		mockMvc.perform(delete("/api/v1/admin/faqs/{id}", faqId))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("FAQ_NOT_FOUND"));
	}

	@Test
	void 문의에_답변하면_답변완료로_바뀐다() throws Exception {
		jdbcTemplate.update("""
				insert into inquiry (member_id, contact_email, inquiry_type, title, content, status,
				                     created_at, updated_at)
				values (null, 'guest@example.com', '배송', '배송 문의', '언제 오나요?', 'RECEIVED', now(), now())
				""");
		Long inquiryId = jdbcTemplate.queryForObject("select id from inquiry where title = '배송 문의'", Long.class);

		mockMvc.perform(get("/api/v1/admin/inquiries").param("status", "RECEIVED"))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].title").value("배송 문의"))
				.andExpect(content().string(not(containsString("guest@example.com"))));
		mockMvc.perform(get("/api/v1/admin/inquiries/{id}", inquiryId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.contactEmail").value("guest@example.com"))
				.andExpect(jsonPath("$.data.content").value("언제 오나요?"));

		// 빈 답변은 답변을 지운다는 뜻이다(#223). 답변 전이면 그대로 접수 상태다.
		patchJson("/api/v1/admin/inquiries/" + inquiryId, """
				{"answer":""}
				""").andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("RECEIVED"));
		patchJson("/api/v1/admin/inquiries/" + inquiryId, """
				{"answer":"내일 도착 예정입니다."}
				""")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("ANSWERED"))
				.andExpect(jsonPath("$.data.answer").value("내일 도착 예정입니다."));

		mockMvc.perform(get("/api/v1/admin/inquiries").param("status", "RECEIVED"))
				.andExpect(jsonPath("$.data.totalElements").value(0));
		mockMvc.perform(get("/api/v1/admin/inquiries").param("status", "ANSWERED"))
				.andExpect(jsonPath("$.data.totalElements").value(1));
		mockMvc.perform(get("/api/v1/admin/inquiries")).andExpect(jsonPath("$.data.totalElements").value(1));
		mockMvc.perform(get("/api/v1/admin/inquiries/{id}", 999_999))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INQUIRY_NOT_FOUND"));
	}

	// ───────── 견적 ─────────

	@Test
	void 견적_문의를_상태별로_조회하고_처리_상태를_바꾼다() throws Exception {
		long quoteId = insertQuote("이음건설");

		mockMvc.perform(get("/api/v1/admin/quotes").param("status", "RECEIVED"))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].companyName").value("이음건설"))
				.andExpect(jsonPath("$.data.content[0].phone").value("0212345678"));

		patchJson("/api/v1/admin/quotes/" + quoteId, """
				{"status":"IN_PROGRESS"}
				""").andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));
		mockMvc.perform(get("/api/v1/admin/quotes").param("status", "RECEIVED"))
				.andExpect(jsonPath("$.data.totalElements").value(0));
		mockMvc.perform(get("/api/v1/admin/quotes")).andExpect(jsonPath("$.data.totalElements").value(1));

		patchJson("/api/v1/admin/quotes/" + quoteId, "{}").andExpect(status().isBadRequest());
		patchJson("/api/v1/admin/quotes/" + quoteId, """
				{"status":"WRONG"}
				""").andExpect(status().isBadRequest());
		patchJson("/api/v1/admin/quotes/999999", """
				{"status":"COMPLETED"}
				""").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("QUOTE_NOT_FOUND"));
	}

	// ───────── 배너 ─────────

	@Test
	void 배너는_세_칸으로_고정이고_칸별_이미지_파일과_대표_상세_문구만_바꾼다() throws Exception {
		mockMvc.perform(get("/api/v1/admin/banners"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(3))
				.andExpect(jsonPath("$.data[*].slot").value(contains(1, 2, 3)))
				.andExpect(jsonPath("$.data[1].imageUrl").doesNotExist())
				.andExpect(jsonPath("$.data[1].title").value(""))
				.andExpect(jsonPath("$.data[1].linkUrl").doesNotExist());

		// 이미지가 없는 칸은 문구만 보낼 수 없고, 거절할 때 파일도 저장하지 않는다.
		long storedFiles = uploadedFileCount();
		putJson("/api/v1/admin/banners/2", """
				{"title":"가볍고 단단한","description":"안전화 최대 15% 할인"}
				""").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BANNER_IMAGE_REQUIRED"));
		mockMvc.perform(multipart(HttpMethod.PUT, "/api/v1/admin/banners/{slot}", 2)
						.file(jsonPart("{\"title\":\"가볍고 단단한\"}")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("BANNER_IMAGE_REQUIRED"));
		assertThat(uploadedFileCount()).isEqualTo(storedFiles);

		byte[] png = com.example.shopping.support.TestImages.png();
		String first = JsonPath.read(mockMvc.perform(multipart(HttpMethod.PUT, "/api/v1/admin/banners/{slot}", 2)
						.file(jsonPart("{\"title\":\"가볍고 단단한\\n안전화 기획전\",\"description\":\"안전화 최대 15% 할인\"}"))
						.file(new MockMultipartFile("image", "banner.png", "image/png", png)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.slot").value(2))
				.andExpect(jsonPath("$.data.imageUrl").value(matchesPattern("/files/[0-9a-f-]{36}\\.png")))
				.andExpect(jsonPath("$.data.title").value("가볍고 단단한\n안전화 기획전"))
				.andExpect(jsonPath("$.data.description").value("안전화 최대 15% 할인"))
				.andExpect(jsonPath("$.data.updatedAt").exists())
				.andReturn().getResponse().getContentAsString(), "$.data.imageUrl");

		// 문구만 바꾸면 이미지는 그대로이고, 이미지를 보내면 이미지도 바뀐다.
		putJson("/api/v1/admin/banners/2", """
				{"title":"새 대표 문구"}
				""").andExpect(status().isOk())
				.andExpect(jsonPath("$.data.imageUrl").value(first))
				.andExpect(jsonPath("$.data.title").value("새 대표 문구"))
				.andExpect(jsonPath("$.data.description").value(""));
		mockMvc.perform(multipart(HttpMethod.PUT, "/api/v1/admin/banners/{slot}", 2)
						.file(jsonPart("{\"title\":\"새 대표 문구\",\"description\":\"상세\"}"))
						.file(new MockMultipartFile("image", "banner.jpg", "image/jpeg",
								com.example.shopping.support.TestImages.jpeg())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.imageUrl").value(matchesPattern("/files/[0-9a-f-]{36}\\.jpg")));
		mockMvc.perform(get("/api/v1/admin/banners"))
				.andExpect(jsonPath("$.data.length()").value(3))
				.andExpect(jsonPath("$.data[0].imageUrl").doesNotExist())
				.andExpect(jsonPath("$.data[1].imageUrl").value(not(first)))
				.andExpect(jsonPath("$.data[1].title").value("새 대표 문구"))
				.andExpect(jsonPath("$.data[1].description").value("상세"))
				.andExpect(jsonPath("$.data[2].imageUrl").doesNotExist());
		assertThat(jdbcTemplate.queryForObject("select count(*) from banner", Long.class)).isEqualTo(1L);

		// 1~3번이 아닌 칸, 이미지가 아닌 파일, 대표 문구 없는 요청은 거절한다.
		mockMvc.perform(multipart(HttpMethod.PUT, "/api/v1/admin/banners/{slot}", 4)
						.file(jsonPart("{\"title\":\"문구\"}"))
						.file(new MockMultipartFile("image", "banner.png", "image/png", png)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("BANNER_NOT_FOUND"));
		mockMvc.perform(multipart(HttpMethod.PUT, "/api/v1/admin/banners/{slot}", 1)
						.file(jsonPart("{\"title\":\"문구\"}"))
						.file(new MockMultipartFile("image", "banner.png", "image/png", "<html>".getBytes())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_FILE"));
		putJson("/api/v1/admin/banners/2", """
				{"title":" "}
				""").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("title"));

		// 등록·삭제와 예전 이미지 전용 API는 없다.
		postJson("/api/v1/admin/banners", """
				{"imageUrl":"/files/first.png"}
				""").andExpect(status().isMethodNotAllowed());
		mockMvc.perform(multipart(HttpMethod.PUT, "/api/v1/admin/banners/{slot}/image", 1)
						.file(new MockMultipartFile("file", "banner.png", "image/png", png)))
				.andExpect(status().is4xxClientError());
		mockMvc.perform(delete("/api/v1/admin/banners/{id}", 1)).andExpect(status().is4xxClientError());
		assertThat(jdbcTemplate.queryForObject("select count(*) from banner", Long.class)).isEqualTo(1L);
	}

	@Test
	void 상품_이미지는_파일로만_받고_잘못되면_아무것도_저장하지_않는다() throws Exception {
		byte[] png = com.example.shopping.support.TestImages.png();
		long storedFiles = uploadedFileCount();

		// 한 장이라도 이미지가 아니면 앞의 이미지도 저장하지 않는다.
		mockMvc.perform(multipart("/api/v1/admin/products")
						.file(jsonPart("{\"name\":\"파일 안전모\",\"basePrice\":1000,\"status\":\"HIDDEN\"}"))
						.file(new MockMultipartFile("images", "a.png", "image/png", png))
						.file(new MockMultipartFile("images", "b.png", "image/png", "<html>".getBytes())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_FILE"));
		// 상품 정보가 잘못돼도 파일을 저장하지 않는다.
		mockMvc.perform(multipart("/api/v1/admin/products")
						.file(jsonPart("{\"name\":\"파일 안전모\",\"basePrice\":1000,\"status\":\"DELETED\"}"))
						.file(new MockMultipartFile("images", "a.png", "image/png", png)))
				.andExpect(status().isBadRequest());
		mockMvc.perform(multipart("/api/v1/admin/products")
						.file(jsonPart("{\"basePrice\":1000}"))
						.file(new MockMultipartFile("images", "a.png", "image/png", png)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[0].field").value("name"));
		// 상품 정보 파트는 JSON(application/json)이어야 한다.
		mockMvc.perform(multipart("/api/v1/admin/products")
						.file(new MockMultipartFile("request", "", MediaType.TEXT_PLAIN_VALUE,
								"{\"name\":\"파일 안전모\",\"basePrice\":1000}".getBytes(StandardCharsets.UTF_8)))
						.file(new MockMultipartFile("images", "a.png", "image/png", png)))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
		assertThat(uploadedFileCount()).isEqualTo(storedFiles);
		assertThat(jdbcTemplate.queryForObject("select count(*) from product where name = '파일 안전모'", Long.class))
				.isZero();
	}

	@Test
	void 상품_JSON에_이미지_주소를_넣으면_조용히_버리지_않고_400으로_알린다() throws Exception {
		// 무시하면 등록은 201인데 이미지만 빠져, 관리자가 이미지가 저장된 줄 안다(#305).
		postJson("/api/v1/admin/products", """
				{"name":"주소 안전모","basePrice":1000,"status":"HIDDEN","imageUrl":"/files/helmet.png"}
				""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.errors[0].field").value("imageUrl"));
		postJson("/api/v1/admin/products", """
				{"name":"주소 안전모","basePrice":1000,"status":"HIDDEN","images":[{"url":"/files/helmet.png"}]}
				""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[0].field").value("images"));
		assertThat(jdbcTemplate.queryForObject("select count(*) from product where name = '주소 안전모'", Long.class))
				.isZero();

		// null은 보내지 않은 것과 같다.
		String created = postJson("/api/v1/admin/products", """
				{"name":"주소 안전모","basePrice":1000,"status":"HIDDEN","imageUrl":null,"images":null}
				""").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		int productId = com.jayway.jsonpath.JsonPath.read(created, "$.data.id");
		mockMvc.perform(patch("/api/v1/admin/products/{id}", productId).contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"바뀌면 안 됨\",\"imageUrl\":\"/files/helmet.png\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[0].field").value("imageUrl"));
	}

	// ───────── 파일 업로드 ─────────

	@Test
	void 이미지를_올리면_서버가_정한_이름으로_저장하고_누구나_내려받을_수_있다() throws Exception {
		byte[] png = com.example.shopping.support.TestImages.png();
		MockMultipartFile file = new MockMultipartFile("file", "../../evil.jsp", "text/plain", png);
		mockMvc.perform(multipart("/api/v1/uploads").file(file).with(anonymous()))
				.andExpect(status().isUnauthorized());

		String body = mockMvc.perform(multipart("/api/v1/uploads").file(file))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String url = JsonPath.read(body, "$.data.url");

		// 클라이언트가 보낸 파일명·확장자가 아니라 내용으로 판별한 확장자가 붙는다.
		assertThat(url).matches("/files/[0-9a-f-]{36}\\.png");
		var response = mockMvc.perform(get(url).with(anonymous()))
				.andExpect(status().isOk())
				.andExpect(content().contentType(MediaType.IMAGE_PNG))
				.andExpect(content().bytes(png))
				.andReturn().getResponse();
		assertThat(response.getHeader("Cache-Control"))
				.contains("public", "max-age=31536000", "immutable");
	}

	@Test
	void 이미지가_아닌_파일은_확장자를_속여도_거부한다() throws Exception {
		MockMultipartFile fake = new MockMultipartFile("file", "photo.png", "image/png",
				"<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));
		MockMultipartFile empty = new MockMultipartFile("file", "photo.png", "image/png", new byte[0]);

		mockMvc.perform(multipart("/api/v1/uploads").file(fake))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_FILE"));
		mockMvc.perform(multipart("/api/v1/uploads").file(empty))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_FILE"));
		mockMvc.perform(multipart("/api/v1/uploads"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		mockMvc.perform(post("/api/v1/uploads").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnsupportedMediaType());
	}

	@Test
	void 로컬_저장소에서는_직접_업로드를_쓸_수_없다고_알린다() throws Exception {
		postJson("/api/v1/uploads/presigned-url", """
				{"contentType":"image/png","contentLength":12}
				""")
				.andExpect(status().isNotImplemented())
				.andExpect(jsonPath("$.code").value("PRESIGNED_UPLOAD_NOT_SUPPORTED"));
		postJson("/api/v1/uploads/complete", """
				{"fileKey":"products/2026/10/a.png"}
				""")
				.andExpect(status().isNotImplemented())
				.andExpect(jsonPath("$.code").value("PRESIGNED_UPLOAD_NOT_SUPPORTED"));
	}

	// ───────── 대시보드 ─────────

	@Test
	void 대시보드는_기간_내_결제_주문과_신규_회원_그리고_대기_중인_문의를_집계한다() throws Exception {
		long memberId = insertMember("buyer@example.com", "구매자", "USER");
		insertMember("admin@example.com", "관리자", "ADMIN");
		insertOrder("ORD-TODAY", memberId, "PAID", 50000, LocalDateTime.now());
		insertOrder("ORD-OLD", memberId, "DELIVERED", 30000, LocalDateTime.now().minusDays(10));
		insertOrder("ORD-CANCELED", memberId, "CANCELED", 70000, LocalDateTime.now());
		insertOrder("ORD-PENDING", memberId, "PENDING", 90000, null);
		insertQuote("이음건설");

		mockMvc.perform(get("/api/v1/admin/dashboard").param("period", "today"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.period").value("TODAY"))
				.andExpect(jsonPath("$.data.paidOrderCount").value(1))
				.andExpect(jsonPath("$.data.salesAmount").value(50000))
				.andExpect(jsonPath("$.data.newMemberCount").value(1))
				.andExpect(jsonPath("$.data.pendingInquiryCount").value(0))
				.andExpect(jsonPath("$.data.pendingQuoteCount").value(1));
		mockMvc.perform(get("/api/v1/admin/dashboard").param("period", "MONTH"))
				.andExpect(jsonPath("$.data.paidOrderCount").value(2))
				.andExpect(jsonPath("$.data.salesAmount").value(80000));
		mockMvc.perform(get("/api/v1/admin/dashboard"))
				.andExpect(jsonPath("$.data.period").value("WEEK"))
				.andExpect(jsonPath("$.data.paidOrderCount").value(1));
		mockMvc.perform(get("/api/v1/admin/dashboard").param("period", "year"))
				.andExpect(status().isBadRequest());
	}

	// ───────── 도우미 ─────────

	private static MockMultipartFile jsonPart(String body) {
		return new MockMultipartFile("request", "", MediaType.APPLICATION_JSON_VALUE,
				body.getBytes(StandardCharsets.UTF_8));
	}

	/** 공개 업로드 폴더에 있는 파일 수 */
	private long uploadedFileCount() throws IOException {
		Path dir = Path.of(uploadDir);
		if (!Files.isDirectory(dir)) {
			return 0;
		}
		try (Stream<Path> files = Files.list(dir)) {
			return files.filter(Files::isRegularFile).count();
		}
	}

	private ResultActions postJson(String url, String body) throws Exception {
		return mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions putJson(String url, String body) throws Exception {
		return mockMvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions patchJson(String url, String body) throws Exception {
		return mockMvc.perform(patch(url).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private String stockAdjustmentUrl(long productId, long skuId) {
		return "/api/v1/admin/products/" + productId + "/skus/" + skuId + "/stock-adjustments";
	}

	private long idOf(ResultActions result) throws Exception {
		String body = result.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.data.id")).longValue();
	}

	private ResultActions adminLogin(String email, String password) throws Exception {
		return postJson("/api/v1/auth/login", credentials(email, password));
	}

	private static String credentials(String email, String password) {
		return """
				{"email":"%s","password":"%s"}
				""".formatted(email, password);
	}

	@Test
	void 관리자_화면은_새로_고친_뒤_관리자_정보를_복원한다() throws Exception {
		long adminId = insertMember("restore-admin@example.com", "복원관리자", "ADMIN");
		long memberId = insertMember("restore-member@example.com", "복원회원", "USER");

		mockMvc.perform(get("/api/v1/admin/me").with(admin(adminId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.id").value(adminId))
				.andExpect(jsonPath("$.data.email").value("restore-admin@example.com"))
				.andExpect(jsonPath("$.data.role").value("ADMIN"))
				.andExpect(jsonPath("$.data.status").value("ACTIVE"));
		// 회원 토큰은 관리자 API에 들어오지 못하고, 관리자 토큰이라도 그 사이 회원으로 바뀌었으면 막는다.
		mockMvc.perform(get("/api/v1/admin/me").with(jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"))))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/admin/me").with(admin(memberId)))
				.andExpect(status().isForbidden());
	}

	private long insertMember(String email, String name, String role) {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, phone, role, status, created_at, updated_at)
				values (?, ?, ?, '01012345678', ?, 'ACTIVE', now(), now())
				""", email, passwordEncoder.encode(PASSWORD), name, role);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private String roleOf(String email) {
		return jdbcTemplate.queryForObject("select role from member where email = ?", String.class, email);
	}

	private org.springframework.test.web.servlet.request.RequestPostProcessor admin(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}

	private org.springframework.test.web.servlet.request.RequestPostProcessor superAdmin(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"),
						new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"));
	}

	private long insertOrder(String orderNo, long memberId, String status, long totalAmount, LocalDateTime paidAt) {
		jdbcTemplate.update("""
				insert into orders (order_no, member_id, status, total_amount, item_amount, discount_amount,
				                    shipping_fee, order_name, recipient, expires_at, paid_at, version,
				                    created_at, updated_at)
				values (?, ?, ?, ?, ?, 0, 0, '산업용 안전모 외 1건', '홍길동', now(), ?, 0, now(), now())
				""", orderNo, memberId, status, totalAmount, totalAmount, paidAt);
		return jdbcTemplate.queryForObject("select id from orders where order_no = ?", Long.class, orderNo);
	}

	/** 주문 품목은 실제로 있는 옵션만 가리킬 수 있으므로(FK 제약) 옵션 하나를 만들어 그 ID를 돌려준다. */
	private long insertSku() {
		jdbcTemplate.update("""
				insert into product (name, base_price, price_visible, status, created_at, updated_at)
				values ('주문된 상품', 25000, true, 'ON_SALE', now(), now())
				""");
		Long productId = jdbcTemplate.queryForObject("select id from product where name = '주문된 상품'", Long.class);
		jdbcTemplate.update("""
				insert into product_sku (product_id, option_name, price, stock, version) values (?, '흰색', 25000, 10, 0)
				""", productId);
		return jdbcTemplate.queryForObject("select id from product_sku where product_id = ?", Long.class, productId);
	}

	private long insertQuote(String companyName) {
		jdbcTemplate.update("""
				insert into quote_inquiry (company_name, manager_name, phone, content, status, created_at, updated_at)
				values (?, '김담당', '0212345678', '안전 솔루션 견적 요청', 'RECEIVED', now(), now())
				""", companyName);
		return jdbcTemplate.queryForObject("select id from quote_inquiry where company_name = ?", Long.class,
				companyName);
	}
}
