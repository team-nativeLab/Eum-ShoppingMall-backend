package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.UUID;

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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.member.entity.BusinessRegistrationNumber;
import com.example.shopping.domain.member.entity.BusinessStatus;
import com.example.shopping.domain.member.entity.Member;

/** 사업자 회원 신청·승인(#283) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class BusinessMemberApiTests {

	private static final long ADMIN_ID = 900L;
	/** 검증 숫자가 맞는 예시 번호(실제 사업자가 아니다) */
	private static final String VALID_NUMBER = "123-45-67891";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void 사업자등록번호는_검증_숫자까지_확인한다() {
		assertThat(BusinessRegistrationNumber.isValid(BusinessRegistrationNumber.normalize(VALID_NUMBER))).isTrue();
		assertThat(BusinessRegistrationNumber.isValid("1234567890")).isFalse();
		assertThat(BusinessRegistrationNumber.normalize("123-4567891")).isEqualTo("1234567891");
		assertThat(BusinessRegistrationNumber.normalize("123-45-6789")).isNull();
		assertThat(BusinessRegistrationNumber.format("1234567891")).isEqualTo(VALID_NUMBER);
	}

	@Test
	void 회원이_신청하면_관리자가_확인해_승인하거나_반려한다() throws Exception {
		long memberId = insertMember();

		apply(memberId, "123-45-67890", "이음안전", "홍길동")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("BUSINESS_REGISTRATION_NUMBER_INVALID"));
		apply(memberId, "12345", "이음안전", "홍길동")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		mockMvc.perform(get("/api/v1/me").with(member(memberId)))
				.andExpect(jsonPath("$.data.business").doesNotExist());

		apply(memberId, "1234567891", " 이음안전 ", "홍길동")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PENDING"))
				.andExpect(jsonPath("$.data.businessRegistrationNumber").value(VALID_NUMBER))
				.andExpect(jsonPath("$.data.companyName").value("이음안전"))
				.andExpect(jsonPath("$.data.reviewedAt").doesNotExist());
		mockMvc.perform(get("/api/v1/me").with(member(memberId)))
				.andExpect(jsonPath("$.data.business.status").value("PENDING"))
				.andExpect(jsonPath("$.data.business.representative").value("홍길동"));

		// 관리자 목록: 확인할 신청만 거르고, 목록에는 사업자등록번호를 싣지 않는다.
		mockMvc.perform(get("/api/v1/admin/users").param("businessStatus", "PENDING").with(admin()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.content[0].id").value(memberId))
				.andExpect(jsonPath("$.data.content[0].businessStatus").value("PENDING"))
				.andExpect(jsonPath("$.data.content[0].businessRegistrationNumber").doesNotExist());
		mockMvc.perform(get("/api/v1/admin/users").param("businessStatus", "APPROVED").with(admin()))
				.andExpect(jsonPath("$.data.content.length()").value(0));

		review(memberId, "REJECTED", null)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		review(memberId, "PENDING", null)
				.andExpect(status().isBadRequest());
		review(memberId, "REJECTED", "사업자등록증의 상호와 다릅니다.")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.business.status").value("REJECTED"))
				.andExpect(jsonPath("$.data.business.rejectReason").value("사업자등록증의 상호와 다릅니다."))
				.andExpect(jsonPath("$.data.business.reviewedAt").exists());
		mockMvc.perform(get("/api/v1/me").with(member(memberId)))
				.andExpect(jsonPath("$.data.business.status").value("REJECTED"))
				.andExpect(jsonPath("$.data.business.rejectReason").value("사업자등록증의 상호와 다릅니다."));

		// 반려 뒤 다시 보내면 다시 확인을 기다린다.
		apply(memberId, VALID_NUMBER, "이음안전 주식회사", "홍길동")
				.andExpect(jsonPath("$.data.status").value("PENDING"))
				.andExpect(jsonPath("$.data.rejectReason").doesNotExist());
		review(memberId, "APPROVED", "무시되는 사유")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.business.status").value("APPROVED"))
				.andExpect(jsonPath("$.data.business.rejectReason").doesNotExist())
				.andExpect(jsonPath("$.data.business.businessRegistrationNumber").value(VALID_NUMBER));

		// 같은 내용이면 승인을 유지하고, 내용을 바꾸면 다시 확인을 기다린다.
		apply(memberId, "1234567891", "이음안전 주식회사", "홍길동")
				.andExpect(jsonPath("$.data.status").value("APPROVED"));
		apply(memberId, VALID_NUMBER, "이음안전 주식회사", "김대표")
				.andExpect(jsonPath("$.data.status").value("PENDING"));

		mockMvc.perform(delete("/api/v1/me/business").with(member(memberId)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/me").with(member(memberId)))
				.andExpect(jsonPath("$.data.business").doesNotExist());
		mockMvc.perform(delete("/api/v1/me/business").with(member(memberId)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("BUSINESS_PROFILE_NOT_FOUND"));
		assertThat(jdbcTemplate.queryForObject(
				"select count(*) from member where id = ? and business_registration_number is null", Long.class,
				memberId)).isEqualTo(1);
	}

	@Test
	void 신청이_없거나_없는_회원이거나_자기_자신이면_심사하지_않는다() throws Exception {
		long memberId = insertMember();
		review(memberId, "APPROVED", null)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("BUSINESS_PROFILE_NOT_FOUND"));
		review(999_999L, "APPROVED", null)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
		review(ADMIN_ID, "APPROVED", null)
				.andExpect(status().isForbidden());
		mockMvc.perform(patch("/api/v1/admin/users/{userId}/business", memberId).with(member(memberId))
						.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"APPROVED\"}"))
				.andExpect(status().isForbidden());
	}

	@Test
	void 탈퇴하면_사업자_회원_신청도_지운다() {
		Member member = Member.create("biz@example.com", "hash", "구매자", null);
		member.requestBusiness("1234567891", "이음안전", "홍길동", LocalDateTime.now());
		member.reviewBusiness(BusinessStatus.APPROVED, null, LocalDateTime.now());
		assertThat(member.isApprovedBusiness()).isTrue();

		member.withdraw(null, null);

		assertThat(member.getBusinessStatus()).isNull();
		assertThat(member.getBusinessRegistrationNumber()).isNull();
		assertThat(member.getBusinessCompanyName()).isNull();
		assertThat(member.getBusinessRepresentative()).isNull();
		assertThat(member.isApprovedBusiness()).isFalse();
	}

	private ResultActions apply(long memberId, String number, String companyName, String representative)
			throws Exception {
		return mockMvc.perform(put("/api/v1/me/business").with(member(memberId))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"businessRegistrationNumber\":\"%s\",\"companyName\":\"%s\",\"representative\":\"%s\"}"
						.formatted(number, companyName, representative)));
	}

	private ResultActions review(long memberId, String status, String reason) throws Exception {
		String body = reason == null ? "{\"status\":\"%s\"}".formatted(status)
				: "{\"status\":\"%s\",\"reason\":\"%s\"}".formatted(status, reason);
		return mockMvc.perform(patch("/api/v1/admin/users/{userId}/business", memberId).with(admin())
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private long insertMember() {
		String email = UUID.randomUUID() + "@example.com";
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values (?, 'not-used', '구매자', 'USER', 'ACTIVE', now(), now())
				""", email);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private RequestPostProcessor admin() {
		return jwt().jwt(token -> token.subject(String.valueOf(ADMIN_ID)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}

	private RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}
}
