package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.home.repository.PopupRepository;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

/** 웹 홈 팝업(#211). 따로 표시하지 않은 테스트는 관리자 권한으로 호출한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(roles = "ADMIN")
class PopupApiTests {

	private static final String POPUP = """
			{"title":" 현장 안전용품 기획전 ","imageUrl":" /files/popup.png ","body":"이번 주 안전모 10% 할인",
			 "visible":true,"sortOrder":1}
			""";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private PopupRepository popupRepository;

	@Autowired
	private EntityManager entityManager;

	@Test
	void 웹_홈은_노출_중인_팝업만_정렬_순서대로_받는다() throws Exception {
		long sale = idOf(create(POPUP)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.title").value("현장 안전용품 기획전"))
				.andExpect(jsonPath("$.data.imageUrl").value("/files/popup.png"))
				.andExpect(jsonPath("$.data.visible").value(true)));
		// 사진 없이 정렬 순서를 비워 보내면 사진 없음, 0번이다.
		long notice = idOf(create("""
				{"title":"배송 안내","imageUrl":"","body":"설 연휴 배송이 늦어집니다."}
				""")
				.andExpect(jsonPath("$.data.imageUrl").doesNotExist())
				.andExpect(jsonPath("$.data.sortOrder").value(0)));
		long hidden = idOf(create(POPUP.replace("현장 안전용품 기획전", "준비 중인 팝업")
				.replace("\"visible\":true", "\"visible\":false").replace("\"sortOrder\":1", "\"sortOrder\":0")));

		mockMvc.perform(get("/api/v1/popups").with(anonymous()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(2))
				.andExpect(jsonPath("$.data[0].id").value(notice))
				.andExpect(jsonPath("$.data[0].body").value("설 연휴 배송이 늦어집니다."))
				.andExpect(jsonPath("$.data[1].id").value(sale))
				.andExpect(jsonPath("$.data[1].visible").doesNotExist())
				.andExpect(jsonPath("$.data[1].sortOrder").doesNotExist());
		// 관리자는 숨긴 팝업도 본다. 정렬 순서가 같으면 최근 등록한 팝업이 앞이다.
		mockMvc.perform(get("/api/v1/admin/popups"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(3))
				.andExpect(jsonPath("$.data[0].id").value(hidden))
				.andExpect(jsonPath("$.data[0].visible").value(false))
				.andExpect(jsonPath("$.data[1].id").value(notice))
				.andExpect(jsonPath("$.data[2].id").value(sale));

		mockMvc.perform(put("/api/v1/admin/popups/{id}", sale).contentType(MediaType.APPLICATION_JSON)
						.content(POPUP.replace("\"visible\":true", "\"visible\":false")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.visible").value(false));
		mockMvc.perform(delete("/api/v1/admin/popups/{id}", notice)).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/popups").with(anonymous()))
				.andExpect(jsonPath("$.data.length()").value(0));
		mockMvc.perform(delete("/api/v1/admin/popups/{id}", notice))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("POPUP_NOT_FOUND"));
	}

	@Test
	void 사진_없이_제목_내용이_비었거나_정렬_순서와_사진_주소가_맞지_않으면_거절한다() throws Exception {
		String textOnly = POPUP.replace(" /files/popup.png ", "");
		create(textOnly.replace(" 현장 안전용품 기획전 ", " ")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		create(textOnly.replace("이번 주 안전모 10% 할인", "")).andExpect(status().isBadRequest());
		create(POPUP.replace("\"sortOrder\":1", "\"sortOrder\":-1")).andExpect(status().isBadRequest());
		// 외부 주소와 data URL은 받지 않는다. 사진 파일은 업로드 API로 올린 뒤 그 주소를 보낸다.
		for (String imageUrl : List.of("https://evil.example/popup.png", "data:image/png;base64,iVBORw0KGgo=",
				"/assets/../files/x.png", "javascript:alert(1)")) {
			create(POPUP.replace(" /files/popup.png ", imageUrl))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_HOME_IMAGE_URL"));
		}
		create(POPUP.replace(" /files/popup.png ", "/assets/web/popup-safety.webp")).andExpect(status().isCreated());
		mockMvc.perform(put("/api/v1/admin/popups/{id}", 999_999).contentType(MediaType.APPLICATION_JSON)
						.content(POPUP))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("POPUP_NOT_FOUND"));
	}

	/** 관리자 화면은 사진만 있는 팝업을 저장할 때 제목·내용을 빼고 보낸다(#307). */
	@Test
	void 사진이_있으면_제목과_내용_없이_등록하고_수정할_수_있다() throws Exception {
		String imageOnly = """
				{"imageUrl":"/files/popup.png","visible":true,"sortOrder":0}
				""";
		long id = idOf(create(imageOnly).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.title").value(""))
				.andExpect(jsonPath("$.data.body").value("")));
		mockMvc.perform(get("/api/v1/popups")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].title").value(""))
				.andExpect(jsonPath("$.data[0].body").value(""))
				.andExpect(jsonPath("$.data[0].imageUrl").value("/files/popup.png"));

		// 글이 있던 팝업에서 글을 지우고 저장해도 된다.
		mockMvc.perform(put("/api/v1/admin/popups/{id}", id).contentType(MediaType.APPLICATION_JSON).content(POPUP))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("현장 안전용품 기획전"));
		mockMvc.perform(put("/api/v1/admin/popups/{id}", id).contentType(MediaType.APPLICATION_JSON).content(imageOnly))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value(""));
	}

	@Test
	void 사진이_없으면_빠진_제목과_내용을_항목별로_알려_준다() throws Exception {
		create("""
				{"imageUrl":" ","title":"제목만","visible":true}
				""").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.errors.length()").value(1))
				.andExpect(jsonPath("$.errors[0].field").value("body"));
		create("{}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[*].field").value(containsInAnyOrder("title", "body")));
	}

	@Test
	void 표시_방식을_저장하고_사진만_보이게_바꿔도_글은_보관한다() throws Exception {
		long id = idOf(create(POPUP.replace("\"visible\":true", "\"visible\":true,\"displayMode\":\"IMAGE_WITH_TEXT\""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.displayMode").value("IMAGE_WITH_TEXT")));
		// 제목·내용을 빼고 사진만으로 바꾸면 저장된 글은 그대로 남는다.
		change(id, "{\"imageUrl\":\"/files/popup.png\",\"displayMode\":\"IMAGE_ONLY\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.displayMode").value("IMAGE_ONLY"))
				.andExpect(jsonPath("$.data.title").value("현장 안전용품 기획전"))
				.andExpect(jsonPath("$.data.body").value("이번 주 안전모 10% 할인"));
		mockMvc.perform(get("/api/v1/popups").with(anonymous()))
				.andExpect(jsonPath("$.data[0].displayMode").value("IMAGE_ONLY"))
				.andExpect(jsonPath("$.data[0].title").value("현장 안전용품 기획전"));
		// 표시 방식을 모르는 이전 화면이 글을 함께 저장하면 지금 방식을 유지한다.
		change(id, POPUP).andExpect(jsonPath("$.data.displayMode").value("IMAGE_ONLY"));
		// 빈 문자열을 보낸 글만 지운다.
		change(id, "{\"title\":\"\",\"imageUrl\":\"/files/popup.png\",\"displayMode\":\"IMAGE_ONLY\"}")
				.andExpect(jsonPath("$.data.title").value(""))
				.andExpect(jsonPath("$.data.body").value("이번 주 안전모 10% 할인"));
	}

	@Test
	void 사진만_보여_주는_팝업은_사진이_필수이고_없는_표시_방식은_거절한다() throws Exception {
		create("{\"title\":\"제목\",\"body\":\"내용\",\"imageUrl\":\" \",\"displayMode\":\"IMAGE_ONLY\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.errors.length()").value(1))
				.andExpect(jsonPath("$.errors[0].field").value("imageUrl"));
		create("{\"imageUrl\":\"/files/popup.png\",\"displayMode\":\"VIDEO\"}").andExpect(status().isBadRequest());
	}

	@Test
	void 표시_방식을_보내지_않으면_내용에_맞게_정한다() throws Exception {
		create("{\"imageUrl\":\"/files/popup.png\"}").andExpect(jsonPath("$.data.displayMode").value("IMAGE_ONLY"));
		create("{\"title\":\"제목\",\"body\":\"내용\"}")
				.andExpect(jsonPath("$.data.displayMode").value("IMAGE_WITH_TEXT"));
		long id = idOf(create(POPUP).andExpect(jsonPath("$.data.displayMode").value("IMAGE_WITH_TEXT")));
		// 이전 화면이 글을 모두 지우면 사진만, 사진을 지우면 글 포함이 된다.
		change(id, "{\"imageUrl\":\"/files/popup.png\"}").andExpect(jsonPath("$.data.displayMode").value("IMAGE_ONLY"));
		change(id, "{\"title\":\"제목\",\"body\":\"내용\"}")
				.andExpect(jsonPath("$.data.displayMode").value("IMAGE_WITH_TEXT"));
	}

	@Test
	void 팝업_사진은_참조_없는_이미지_정리가_지우지_않게_알린다() throws Exception {
		create(POPUP).andExpect(status().isCreated());
		create(POPUP.replace(" /files/popup.png ", "")).andExpect(status().isCreated());
		entityManager.flush();

		assertThat(popupRepository.findAllImageUrls()).containsExactly("/files/popup.png");
	}

	@Test
	@WithAnonymousUser
	void 비회원은_팝업을_바꿀_수_없다() throws Exception {
		create(POPUP).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/v1/popups")).andExpect(status().isOk());
	}

	@Test
	@WithMockUser
	void 일반_회원은_팝업을_바꿀_수_없다() throws Exception {
		create(POPUP).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/admin/popups")).andExpect(status().isForbidden());
	}

	private ResultActions change(long id, String body) throws Exception {
		return mockMvc.perform(put("/api/v1/admin/popups/{id}", id).contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	private ResultActions create(String body) throws Exception {
		return mockMvc.perform(post("/api/v1/admin/popups").contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static long idOf(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.data.id"))
				.longValue();
	}
}
