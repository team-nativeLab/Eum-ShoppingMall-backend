package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

/** 회원의 답변 전 1:1 문의 취소와, 같은 문의가 여러 번 접수되지 않게 하는 처리(#299). 연락처·이메일은 모두 가짜 값이다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class InquiryCancelAndDuplicateTests {

	private static final String MEMBER_INQUIRY = """
			{"inquiryType":"배송","title":"배송 문의","content":"언제 오나요?"}
			""";
	private static final String GUEST_INQUIRY = """
			{"inquiryType":"교환","title":"사이즈 교환","content":"L로 바꾸고 싶어요","contactEmail":"guest@example.com",
			 "privacyAgreed":true}
			""";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	// 트랜잭션 없이 도는 다른 테스트가 남긴 문의를 세지 않도록 이 테스트에서 만든 것만 센다.
	private long baselineId;

	@BeforeEach
	void rememberBaseline() {
		baselineId = jdbcTemplate.queryForObject("select coalesce(max(id), 0) from inquiry", Long.class);
	}

	@Test
	void 회원은_답변_전_내_문의를_취소하고_취소한_문의는_목록과_상세에서_사라진다() throws Exception {
		long ownerId = insertMember("cancel-owner@example.com");
		long inquiryId = idOf(create(member(ownerId), MEMBER_INQUIRY, null).andExpect(status().isCreated()));

		mockMvc.perform(delete("/api/v1/support/inquiries/{id}", inquiryId).with(member(ownerId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		mockMvc.perform(get("/api/v1/support/inquiries/{id}", inquiryId).with(member(ownerId)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INQUIRY_NOT_FOUND"));
		mockMvc.perform(get("/api/v1/support/inquiries").with(member(ownerId)))
				.andExpect(jsonPath("$.data.totalElements").value(0));
		// 같은 요청을 다시 보내면 이미 없는 문의다.
		mockMvc.perform(delete("/api/v1/support/inquiries/{id}", inquiryId).with(member(ownerId)))
				.andExpect(status().isNotFound());
	}

	@Test
	void 답변이_달린_문의는_취소할_수_없다() throws Exception {
		long ownerId = insertMember("cancel-answered@example.com");
		long inquiryId = idOf(create(member(ownerId), MEMBER_INQUIRY, null));
		jdbcTemplate.update("update inquiry set status = 'ANSWERED', answer = '내일 도착합니다.' where id = ?", inquiryId);

		mockMvc.perform(delete("/api/v1/support/inquiries/{id}", inquiryId).with(member(ownerId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("INQUIRY_ANSWERED"));
		assertThat(count()).isEqualTo(1);
	}

	@Test
	void 남의_문의와_비회원_문의는_취소할_수_없고_로그인하지_않으면_401이다() throws Exception {
		long ownerId = insertMember("cancel-mine@example.com");
		long otherId = insertMember("cancel-other@example.com");
		long memberInquiry = idOf(create(member(ownerId), MEMBER_INQUIRY, null));
		long guestInquiry = idOf(create(null, GUEST_INQUIRY, null));

		for (long id : new long[] { memberInquiry, guestInquiry, 999_999 }) {
			mockMvc.perform(delete("/api/v1/support/inquiries/{id}", id).with(member(otherId)))
					.andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("INQUIRY_NOT_FOUND"));
		}
		mockMvc.perform(delete("/api/v1/support/inquiries/{id}", memberInquiry))
				.andExpect(status().isUnauthorized());
		assertThat(count()).isEqualTo(2);
	}

	@Test
	void 같은_Idempotency_Key로_다시_보내면_처음_접수_건을_돌려준다() throws Exception {
		long firstId = idOf(create(null, GUEST_INQUIRY, "guest-retry-0001")
				.andExpect(status().isCreated())
				.andExpect(header().string("Idempotency-Replayed", "false")));

		long replayId = idOf(create(null, GUEST_INQUIRY, "guest-retry-0001")
				.andExpect(status().isCreated())
				.andExpect(header().string("Idempotency-Replayed", "true")));

		assertThat(replayId).isEqualTo(firstId);
		assertThat(count()).isEqualTo(1);
	}

	@Test
	void 같은_키로_다른_내용을_보내거나_키_형식이_틀리면_접수하지_않는다() throws Exception {
		create(null, GUEST_INQUIRY, "guest-retry-0002").andExpect(status().isCreated());

		create(null, GUEST_INQUIRY.replace("L로", "XL로"), "guest-retry-0002")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_CONFLICT"));
		create(null, GUEST_INQUIRY, "한글은 안 됩니다")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_INVALID"));
		assertThat(count()).isEqualTo(1);
	}

	@Test
	void 키가_없어도_같은_사람이_1분_안에_같은_내용을_보내면_처음_접수_건을_돌려준다() throws Exception {
		long ownerId = insertMember("dup-owner@example.com");
		long first = idOf(create(member(ownerId), MEMBER_INQUIRY, null));
		long again = idOf(create(member(ownerId), MEMBER_INQUIRY, null)
				.andExpect(status().isCreated())
				.andExpect(header().string("Idempotency-Replayed", "true")));
		long guestFirst = idOf(create(null, GUEST_INQUIRY, null));
		long guestAgain = idOf(create(null, GUEST_INQUIRY, null));

		assertThat(again).isEqualTo(first);
		assertThat(guestAgain).isEqualTo(guestFirst);
		assertThat(count()).isEqualTo(2);

		// 내용이나 보낸 사람이 다르면 새 문의다.
		create(member(ownerId), MEMBER_INQUIRY.replace("언제", "몇 시에"), null)
				.andExpect(header().string("Idempotency-Replayed", "false"));
		create(null, GUEST_INQUIRY.replace("guest@", "other-guest@"), null)
				.andExpect(header().string("Idempotency-Replayed", "false"));
		// 1분이 지나면 같은 내용도 새로 접수한다.
		jdbcTemplate.update("update inquiry set created_at = dateadd('MINUTE', -2, created_at) where id > ?", baselineId);
		create(member(ownerId), MEMBER_INQUIRY, null).andExpect(header().string("Idempotency-Replayed", "false"));
		assertThat(count()).isEqualTo(5);
	}

	@Test
	void 보존_기간_7일이_지난_키는_새_접수에_다시_쓸_수_있다() throws Exception {
		long oldId = idOf(create(null, GUEST_INQUIRY, "guest-retry-0003"));
		jdbcTemplate.update("update inquiry set created_at = dateadd('DAY', -8, created_at) where id = ?", oldId);

		long newId = idOf(create(null, GUEST_INQUIRY, "guest-retry-0003")
				.andExpect(header().string("Idempotency-Replayed", "false")));

		assertThat(newId).isNotEqualTo(oldId);
		assertThat(jdbcTemplate.queryForObject("select idempotency_key from inquiry where id = ?", String.class,
				oldId)).isNull();
	}

	private ResultActions create(RequestPostProcessor user, String body, String idempotencyKey) throws Exception {
		MockHttpServletRequestBuilder request = post("/api/v1/support/inquiries")
				.contentType(MediaType.APPLICATION_JSON).content(body);
		if (idempotencyKey != null) {
			request.header("Idempotency-Key", idempotencyKey);
		}
		return mockMvc.perform(user == null ? request : request.with(user));
	}

	private long count() {
		return jdbcTemplate.queryForObject("select count(*) from inquiry where id > ?", Long.class, baselineId);
	}

	private static long idOf(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.data.id"))
				.longValue();
	}

	private static RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}

	private long insertMember(String email) {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values (?, 'hash', '문의회원', 'USER', 'ACTIVE', now(), now())
				""", email);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}
}
