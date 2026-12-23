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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

/**
 * 비회원 문의의 연락처별 하루 접수 제한과 조회 비밀번호 실패 제한(#303). 센 값은 롤백되지 않으므로 테스트마다 다른 연락처를 쓴다.
 */
@SpringBootTest(properties = { "security.guest-inquiry.daily-limit=2",
		"security.guest-inquiry.max-password-failures=3" })
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class GuestInquiryLimitTests {

	private static final String LOOKUP = "/api/v1/support/guest-inquiries/lookup";
	private static final String CANCEL = "/api/v1/support/guest-inquiries/cancel";

	@Autowired
	private MockMvc mockMvc;

	@Test
	void 같은_전화번호나_이메일로는_하루_한도까지만_접수한다() throws Exception {
		create("문의 1", "010-0000-0001", "limit-a@example.com").andExpect(status().isCreated());
		create("문의 2", "01000000001", "limit-b@example.com").andExpect(status().isCreated());

		// 이메일을 바꿔도 전화번호가 같으면, 전화번호를 바꿔도 이메일이 같으면 함께 센다.
		create("문의 3", "010-0000-0001", "limit-c@example.com").andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("INQUIRY_DAILY_LIMIT_EXCEEDED"));
		create("문의 4", null, "limit-a@example.com").andExpect(status().isCreated());
		create("문의 5", null, "LIMIT-A@example.com").andExpect(status().isTooManyRequests());
		// 다른 연락처는 막지 않는다.
		create("문의 6", null, "limit-d@example.com").andExpect(status().isCreated());
	}

	@Test
	void 재전송은_접수로_세지_않고_취소해도_접수_수는_줄지_않는다() throws Exception {
		long first = idOf(create("재전송", null, "limit-replay@example.com"));
		for (int i = 0; i < 3; i++) {
			create("재전송", null, "limit-replay@example.com").andExpect(status().isCreated())
					.andExpect(header().string("Idempotency-Replayed", "true"));
		}
		access(CANCEL, first, "guest-pass-1").andExpect(status().isOk());
		create("두 번째", null, "limit-replay@example.com").andExpect(status().isCreated());
		create("세 번째", null, "limit-replay@example.com").andExpect(status().isTooManyRequests());
	}

	@Test
	void 회원은_연락처별_접수_제한을_받지_않는다() throws Exception {
		for (int i = 0; i < 4; i++) {
			mockMvc.perform(post("/api/v1/support/inquiries").with(jwt().jwt(token -> token.subject("1"))
							.authorities(new SimpleGrantedAuthority("ROLE_USER"))).contentType(MediaType.APPLICATION_JSON)
							.content(body("회원 " + i, null, "limit-member@example.com")))
					.andExpect(status().isCreated());
		}
	}

	@Test
	void 비밀번호를_여러_번_틀리면_맞는_비밀번호도_잠시_받지_않는다() throws Exception {
		long locked = idOf(create("잠길 문의", null, "limit-lock@example.com"));
		long other = idOf(create("다른 문의", null, "limit-lock@example.com"));

		// 조회와 취소에서 틀린 횟수를 함께 센다.
		access(LOOKUP, locked, "wrong-pass-1").andExpect(status().isNotFound());
		access(CANCEL, locked, "wrong-pass-2").andExpect(status().isNotFound());
		access(LOOKUP, locked, "wrong-pass-3").andExpect(status().isNotFound());
		for (String path : new String[] { LOOKUP, CANCEL }) {
			access(path, locked, "guest-pass-1").andExpect(status().isTooManyRequests())
					.andExpect(jsonPath("$.code").value("INQUIRY_PASSWORD_LOCKED"));
		}
		access(LOOKUP, other, "guest-pass-1").andExpect(status().isOk());
	}

	@Test
	void 없는_문의도_똑같이_잠겨_문의가_있는지_알_수_없다() throws Exception {
		for (int i = 0; i < 3; i++) {
			access(LOOKUP, 888_888, "wrong-pass-1").andExpect(status().isNotFound());
		}
		access(LOOKUP, 888_888, "wrong-pass-1").andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("INQUIRY_PASSWORD_LOCKED"));
	}

	@Test
	void 맞는_비밀번호를_넣으면_틀린_횟수를_처음부터_다시_센다() throws Exception {
		long id = idOf(create("초기화", null, "limit-reset@example.com"));
		for (int round = 0; round < 2; round++) {
			access(LOOKUP, id, "wrong-pass-1").andExpect(status().isNotFound());
			access(LOOKUP, id, "wrong-pass-1").andExpect(status().isNotFound());
			access(LOOKUP, id, "guest-pass-1").andExpect(status().isOk());
		}
	}

	private ResultActions create(String title, String phone, String email) throws Exception {
		return mockMvc.perform(post("/api/v1/support/inquiries").contentType(MediaType.APPLICATION_JSON)
				.content(body(title, phone, email)));
	}

	private static String body(String title, String phone, String email) {
		return """
				{"inquiryType":"교환","title":"%s","content":"가짜 문의입니다.","contactEmail":"%s"%s,
				 "privacyAgreed":true,"guestPassword":"guest-pass-1"}
				""".formatted(title, email, phone == null ? "" : ",\"contactPhone\":\"" + phone + "\"");
	}

	private ResultActions access(String path, long inquiryId, String password) throws Exception {
		return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("""
				{"inquiryId":%d,"password":"%s"}
				""".formatted(inquiryId, password)));
	}

	private static long idOf(ResultActions result) throws Exception {
		String body = result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		assertThat(body).contains("\"id\"");
		return ((Number) JsonPath.read(body, "$.data.id")).longValue();
	}
}
