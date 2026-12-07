package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.jayway.jsonpath.JsonPath;

/** 관리자 적립금의 중복 방지·원자성과 재시도 응답을 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminPointIdempotencyTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private long adminId;
	private long buyerId;

	@BeforeEach
	void members() {
		String suffix = UUID.randomUUID().toString();
		adminId = insertMember("admin-" + suffix + "@example.test", "ADMIN");
		buyerId = insertMember("buyer-" + suffix + "@example.test", "USER");
	}

	@Test
	void 성공_후_응답_시간초과로_재시도해도_같은_원장결과를_돌려준다() throws Exception {
		String key = UUID.randomUUID().toString();
		MvcResult first = adjust(key, 125, "포인트 보상")
				.andExpect(status().isCreated())
				.andReturn();
		// 최초 처리는 커밋됐지만 클라이언트가 성공 응답을 받지 못한 상황을 재현한다.
		Number firstId = JsonPath.read(first.getResponse().getContentAsString(), "$.data.id");
		assertThat(first.getResponse().getHeader("Idempotency-Replayed")).isEqualTo("false");

		MvcResult retry = adjust(key, 125, "포인트 보상")
				.andExpect(status().isCreated())
				.andReturn();
		assertThat(JsonPath.<Number>read(retry.getResponse().getContentAsString(), "$.data.id")).isEqualTo(firstId);
		assertThat(retry.getResponse().getHeader("Idempotency-Replayed")).isEqualTo("true");
		assertThat(balance()).isEqualTo(125);
		assertThat(ledgerCount()).isOne();
	}

	@Test
	void 같은_키의_처리_결과를_GET으로_조회하고_조회는_아무것도_바꾸지_않는다() throws Exception {
		String key = "grant:" + UUID.randomUUID();
		MvcResult first = adjust(key, 300, "이벤트 보상").andExpect(status().isCreated()).andReturn();
		Number firstId = JsonPath.read(first.getResponse().getContentAsString(), "$.data.id");

		for (int i = 0; i < 2; i++) {
			mockMvc.perform(get("/api/v1/admin/points/idempotency-keys/{key}", key).with(admin()))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.data.idempotencyKey").value(key))
					.andExpect(jsonPath("$.data.result.id").value(firstId))
					.andExpect(jsonPath("$.data.result.amount").value(300))
					.andExpect(jsonPath("$.data.processedAt").exists())
					.andExpect(jsonPath("$.data.expiresAt").exists());
		}
		assertThat(balance()).isEqualTo(300);
		assertThat(ledgerCount()).isOne();

		// 키 범위는 관리자마다다. 다른 관리자에게는 없는 키다.
		long otherAdmin = insertMember("admin2-" + UUID.randomUUID() + "@example.test", "ADMIN");
		mockMvc.perform(get("/api/v1/admin/points/idempotency-keys/{key}", key)
						.with(jwt().jwt(token -> token.subject(String.valueOf(otherAdmin)))
								.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_NOT_FOUND"));
		mockMvc.perform(get("/api/v1/admin/points/idempotency-keys/{key}", "never-used-" + UUID.randomUUID())
						.with(admin()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_NOT_FOUND"));
		mockMvc.perform(get("/api/v1/admin/points/idempotency-keys/{key}", "bad key!").with(admin()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_INVALID"));
		// 키 없이 지급하면 400이고 아무것도 지급하지 않는다.
		mockMvc.perform(post("/api/v1/admin/points").with(admin()).contentType(MediaType.APPLICATION_JSON)
						.content(body(100, "키 없음")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
		assertThat(balance()).isEqualTo(300);
	}

	@Test
	void 동시_동일_키_요청은_원장과_잔액에_한번만_반영한다() throws Exception {
		String key = UUID.randomUUID().toString();
		ExecutorService pool = Executors.newFixedThreadPool(2);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		try {
			Future<MvcResult> first = pool.submit(() -> concurrentAdjust(ready, start, key));
			Future<MvcResult> second = pool.submit(() -> concurrentAdjust(ready, start, key));
			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			MvcResult a = first.get(20, TimeUnit.SECONDS);
			MvcResult b = second.get(20, TimeUnit.SECONDS);
			assertThat(a.getResponse().getStatus()).isEqualTo(201);
			assertThat(b.getResponse().getStatus()).isEqualTo(201);
			assertThat(JsonPath.<Number>read(a.getResponse().getContentAsString(), "$.data.id"))
					.isEqualTo(JsonPath.<Number>read(b.getResponse().getContentAsString(), "$.data.id"));
			assertThat(balance()).isEqualTo(125);
			assertThat(ledgerCount()).isOne();
		} finally {
			pool.shutdownNow();
		}
	}

	@Test
	void 같은_키에_다른_본문을_보내면_충돌시키고_원장은_바꾸지_않는다() throws Exception {
		String key = UUID.randomUUID().toString();
		adjust(key, 125, "포인트 보상").andExpect(status().isCreated());
		adjust(key, 126, "포인트 보상")
				.andExpect(status().isConflict())
				.andExpect(json -> assertThat((String) com.jayway.jsonpath.JsonPath.read(
						json.getResponse().getContentAsString(), "$.code")).isEqualTo("IDEMPOTENCY_KEY_CONFLICT"));
		assertThat(balance()).isEqualTo(125);
		assertThat(ledgerCount()).isOne();
	}

	@Test
	void 보존_기간이_지난_키는_새_요청으로_처리된다() throws Exception {
		String key = UUID.randomUUID().toString();
		adjust(key, 125, "포인트 보상").andExpect(status().isCreated());
		jdbcTemplate.update("update admin_point_idempotency set created_at = ? where admin_id = ? and idempotency_key = ?",
				LocalDateTime.now().minusDays(8), adminId, key);
		adjust(key, 125, "포인트 보상").andExpect(status().isCreated())
				.andExpect(json -> assertThat(json.getResponse().getHeader("Idempotency-Replayed")).isEqualTo("false"));
		assertThat(balance()).isEqualTo(250);
		assertThat(ledgerCount()).isEqualTo(2);
	}

	@Test
	void 키가_없거나_형식이_잘못되면_반영하지_않는다() throws Exception {
		mockMvc.perform(post("/api/v1/admin/points").with(admin()).contentType(MediaType.APPLICATION_JSON)
				.content(body(125, "포인트 보상")))
				.andExpect(status().isBadRequest())
				.andExpect(json -> assertThat((String) com.jayway.jsonpath.JsonPath.read(
						json.getResponse().getContentAsString(), "$.code")).isEqualTo("IDEMPOTENCY_KEY_REQUIRED"));
		assertThat(balance()).isZero();
		assertThat(ledgerCount()).isZero();
	}

	private MvcResult concurrentAdjust(CountDownLatch ready, CountDownLatch start, String key) throws Exception {
		ready.countDown();
		if (!start.await(5, TimeUnit.SECONDS)) {
			throw new IllegalStateException("Concurrent request start timed out");
		}
		return adjust(key, 125, "포인트 보상").andReturn();
	}

	private org.springframework.test.web.servlet.ResultActions adjust(String key, long amount, String reason)
			throws Exception {
		return mockMvc.perform(post("/api/v1/admin/points").with(admin()).header("Idempotency-Key", key)
				.contentType(MediaType.APPLICATION_JSON).content(body(amount, reason)));
	}

	private String body(long amount, String reason) {
		return """
				{"memberId":%d,"amount":%d,"reason":"%s"}
				""".formatted(buyerId, amount, reason);
	}

	private RequestPostProcessor admin() {
		return jwt().jwt(token -> token.subject(String.valueOf(adminId)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}

	private long insertMember(String email, String role) {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values (?, '!test!', '테스트', ?, 'ACTIVE', now(), now())
				""", email, role);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private long balance() {
		return jdbcTemplate.queryForObject("select point_balance from member where id = ?", Long.class, buyerId);
	}

	private long ledgerCount() {
		return jdbcTemplate.queryForObject("select count(*) from point_history where member_id = ?", Long.class, buyerId);
	}
}
