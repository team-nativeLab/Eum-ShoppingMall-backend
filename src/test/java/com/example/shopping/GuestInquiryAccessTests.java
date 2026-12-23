package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.support.dto.request.GuestInquiryAccessRequest;
import com.example.shopping.domain.support.dto.request.InquiryCreateRequest;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

/** 비회원이 문의번호와 접수 때 정한 비밀번호로 자기 문의를 조회·취소한다(#303). 연락처·비밀번호는 모두 가짜 값이다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class GuestInquiryAccessTests {

	private static final String LOOKUP = "/api/v1/support/guest-inquiries/lookup";
	private static final String CANCEL = "/api/v1/support/guest-inquiries/cancel";
	private static final String PASSWORD = "guest-pass-1";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	@Test
	void 비회원은_문의번호와_비밀번호로_문의와_답변을_조회한다() throws Exception {
		long id = createGuest("조회 문의", PASSWORD);

		access(LOOKUP, id, PASSWORD).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.id").value(id))
				.andExpect(jsonPath("$.data.title").value("조회 문의"))
				.andExpect(jsonPath("$.data.status").value("RECEIVED"))
				.andExpect(jsonPath("$.data.contactEmail").doesNotExist())
				.andExpect(jsonPath("$.data.contactPhone").doesNotExist());

		jdbcTemplate.update("update inquiry set status = 'ANSWERED', answer = '교환해 드립니다.' where id = ?", id);
		entityManager.clear();
		access(LOOKUP, id, PASSWORD).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("ANSWERED"))
				.andExpect(jsonPath("$.data.answer").value("교환해 드립니다."));
		// 비밀번호는 원문으로 저장하지 않는다.
		assertThat(jdbcTemplate.queryForObject("select guest_password_hash from inquiry where id = ?", String.class, id))
				.startsWith("$2").doesNotContain(PASSWORD);
	}

	@Test
	void 비밀번호가_틀리거나_없는_문의이거나_회원_문의이면_똑같이_404다() throws Exception {
		long guest = createGuest("비밀번호 있는 문의", PASSWORD);
		long withoutPassword = createGuest("비밀번호 없는 문의", null);
		long memberInquiry = idOf(mockMvc.perform(json(post("/api/v1/support/inquiries"), """
				{"inquiryType":"배송","title":"회원 문의","content":"언제 오나요?","guestPassword":"%s"}
				""".formatted(PASSWORD)).with(jwt().jwt(token -> token.subject("1"))
						.authorities(new SimpleGrantedAuthority("ROLE_USER")))).andExpect(status().isCreated()));

		for (String path : new String[] { LOOKUP, CANCEL }) {
			access(path, guest, "wrong-pass-1").andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("INQUIRY_NOT_FOUND"));
			for (long id : new long[] { withoutPassword, memberInquiry, 999_999 }) {
				access(path, id, PASSWORD).andExpect(status().isNotFound())
						.andExpect(jsonPath("$.code").value("INQUIRY_NOT_FOUND"));
			}
		}
		// 회원 문의에는 비밀번호를 저장하지 않는다.
		assertThat(jdbcTemplate.queryForObject("select guest_password_hash from inquiry where id = ?", String.class,
				memberInquiry)).isNull();
		assertThat(exists(guest)).isTrue();
		assertThat(exists(memberInquiry)).isTrue();
	}

	@Test
	void 비회원은_답변_전_문의만_취소한다() throws Exception {
		long waiting = createGuest("취소할 문의", PASSWORD);
		long answered = createGuest("답변된 문의", PASSWORD);
		jdbcTemplate.update("update inquiry set status = 'ANSWERED', answer = '답변' where id = ?", answered);

		access(CANCEL, waiting, PASSWORD).andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
		assertThat(exists(waiting)).isFalse();
		access(LOOKUP, waiting, PASSWORD).andExpect(status().isNotFound());
		access(CANCEL, waiting, PASSWORD).andExpect(status().isNotFound());

		access(CANCEL, answered, PASSWORD).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("INQUIRY_ANSWERED"));
		assertThat(exists(answered)).isTrue();
	}

	@Test
	void 비밀번호는_8자부터_64자까지_공백_없이_받는다() throws Exception {
		for (String password : new String[] { "short-1", "with space 1", "한글비밀번호입니다", "a".repeat(65) }) {
			create(guest("형식 확인", password), null).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
					.andExpect(jsonPath("$.errors[0].field").value("guestPassword"));
		}
		mockMvc.perform(json(post(LOOKUP), "{\"password\":\"guest-pass-1\"}")).andExpect(status().isBadRequest());
		mockMvc.perform(json(post(LOOKUP), "{\"inquiryId\":1}")).andExpect(status().isBadRequest());
	}

	@Test
	void 비밀번호가_다르면_같은_접수로_보지_않는다() throws Exception {
		long first = idOf(create(guest("재전송 문의", PASSWORD), "guest-access-1").andExpect(status().isCreated()));

		assertThat(idOf(create(guest("재전송 문의", PASSWORD), "guest-access-1")
				.andExpect(header().string("Idempotency-Replayed", "true")))).isEqualTo(first);
		create(guest("재전송 문의", "other-pass-1"), "guest-access-1").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_CONFLICT"));
		// 키가 없을 때도 비밀번호가 다르면 새 문의다. 처음 건을 돌려주면 새로 정한 비밀번호로 조회할 수 없다.
		create(guest("재전송 문의", PASSWORD), null).andExpect(header().string("Idempotency-Replayed", "true"));
		create(guest("재전송 문의", "other-pass-1"), null)
				.andExpect(header().string("Idempotency-Replayed", "false"));
	}

	@Test
	void 요청_객체를_출력해도_비밀번호와_연락처가_남지_않는다() {
		assertThat(new GuestInquiryAccessRequest(1L, PASSWORD).toString()).doesNotContain(PASSWORD);
		assertThat(new InquiryCreateRequest("교환", "제목", "내용", "010-0000-0000", "guest@example.com", true, PASSWORD)
				.toString()).doesNotContain(PASSWORD, "010-0000-0000", "guest@example.com");
	}

	private long createGuest(String title, String password) throws Exception {
		return idOf(create(guest(title, password), null).andExpect(status().isCreated()));
	}

	private static String guest(String title, String password) {
		return """
				{"inquiryType":"교환","title":"%s","content":"L로 바꾸고 싶어요","contactEmail":"guest@example.com",
				 "privacyAgreed":true%s}
				""".formatted(title, password == null ? "" : ",\"guestPassword\":\"" + password + "\"");
	}

	private ResultActions create(String body, String idempotencyKey) throws Exception {
		MockHttpServletRequestBuilder request = json(post("/api/v1/support/inquiries"), body);
		if (idempotencyKey != null) {
			request.header("Idempotency-Key", idempotencyKey);
		}
		return mockMvc.perform(request);
	}

	private ResultActions access(String path, long inquiryId, String password) throws Exception {
		return mockMvc.perform(json(post(path), """
				{"inquiryId":%d,"password":"%s"}
				""".formatted(inquiryId, password)));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private boolean exists(long inquiryId) {
		return jdbcTemplate.queryForObject("select count(*) from inquiry where id = ?", Long.class, inquiryId) == 1;
	}

	private static long idOf(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.data.id"))
				.longValue();
	}
}
