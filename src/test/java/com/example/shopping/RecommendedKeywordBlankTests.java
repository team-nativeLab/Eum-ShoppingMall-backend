package com.example.shopping;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** 추천 검색어(2-3): 빈 검색어는 저장하지 않고, DB에 남은 빈 값도 응답에서 뺀다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(roles = "ADMIN")
class RecommendedKeywordBlankTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void API를_거치지_않고_들어간_빈_검색어는_응답에서_빠진다() throws Exception {
		// 운영 DB와 같은 상태(시드의 한글이 빠져 빈 문자열만 남음)
		jdbcTemplate.update("""
				insert into site_setting (setting_key, value_json, created_at, updated_at)
				values ('recommended-keywords', '{"keywords":["","안전화"," ",""]}', now(), now())
				""");
		mockMvc.perform(get("/api/v1/search/recommended-keywords"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0]").value("안전화"));
		mockMvc.perform(get("/api/v1/admin/search/recommended-keywords"))
				.andExpect(jsonPath("$.data.keywords.length()").value(1));
	}

	@Test
	void 빈_검색어나_공백뿐인_검색어는_저장하지_않는다() throws Exception {
		for (String body : new String[] { "{\"keywords\":[\"\"]}", "{\"keywords\":[\"안전모\",\"   \"]}",
				"{\"keywords\":[null]}" }) {
			mockMvc.perform(put("/api/v1/admin/search/recommended-keywords").contentType(MediaType.APPLICATION_JSON)
							.content(body))
					.andExpect(status().isBadRequest());
		}
		mockMvc.perform(put("/api/v1/admin/search/recommended-keywords").contentType(MediaType.APPLICATION_JSON)
						.content("{\"keywords\":[\" 안전화 \",\"안전모\"]}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.keywords[0]").value("안전화"));
		mockMvc.perform(get("/api/v1/search/recommended-keywords"))
				.andExpect(jsonPath("$.data.length()").value(2));
	}
}
