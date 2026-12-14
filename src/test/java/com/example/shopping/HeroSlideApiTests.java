package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.support.TestImages;
import com.jayway.jsonpath.JsonPath;

/** 홈 맨 위 히어로 슬라이드 관리. 따로 표시하지 않은 요청은 관리자 권한으로 호출한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(roles = "ADMIN")
class HeroSlideApiTests {

	private static final String SLIDE = """
			{"eyebrow":"EVENT","title":["가볍고 단단한","안전화 기획전"],"description":"스틸워크 안전화 최대 15% 할인",
			 "ctaLabel":"기획전 바로가기","destination":"/events/safety-shoes"}
			""";

	@Autowired
	private MockMvc mockMvc;

	@Value("${upload.dir}")
	private String uploadDir;

	@Test
	void 히어로_슬라이드를_이미지_파일과_문구_버튼_경로로_등록하고_고객_홈에_보여_준다() throws Exception {
		mockMvc.perform(get("/api/v1/admin/home/hero-slides"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(0));

		String body = create(SLIDE, TestImages.png())
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.id").value(matchesPattern("hero-[0-9a-f]{16}")))
				.andExpect(jsonPath("$.data.eyebrow").value("EVENT"))
				.andExpect(jsonPath("$.data.title[1]").value("안전화 기획전"))
				.andExpect(jsonPath("$.data.description").value("스틸워크 안전화 최대 15% 할인"))
				.andExpect(jsonPath("$.data.ctaLabel").value("기획전 바로가기"))
				.andExpect(jsonPath("$.data.destination").value("/events/safety-shoes"))
				.andExpect(jsonPath("$.data.imageUrl").value(matchesPattern("/files/[0-9a-f-]{36}\\.png")))
				.andReturn().getResponse().getContentAsString();
		String id = JsonPath.read(body, "$.data.id");
		String imageUrl = JsonPath.read(body, "$.data.imageUrl");
		// 버튼 문구를 보내지 않으면 기본 문구를 쓴다.
		create(SLIDE.replace("\"ctaLabel\":\"기획전 바로가기\",", ""), TestImages.jpeg())
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.ctaLabel").value("자세히 보기"));

		mockMvc.perform(get("/api/v1/home").with(anonymous()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.heroSlides.length()").value(2))
				.andExpect(jsonPath("$.data.heroSlides[0].id").value(id))
				.andExpect(jsonPath("$.data.heroSlides[0].title[0]").value("가볍고 단단한"))
				.andExpect(jsonPath("$.data.heroSlides[0].imageUrl").value(imageUrl))
				.andExpect(jsonPath("$.data.heroSlides[0].destination").value("/events/safety-shoes"));
		// 홈 편성 화면에서도 같은 목록이다.
		mockMvc.perform(get("/api/v1/admin/home"))
				.andExpect(jsonPath("$.data.heroSlides.length()").value(2))
				.andExpect(jsonPath("$.data.heroSlides[0].id").value(id));
	}

	@Test
	void 문구만_바꾸면_이미지는_그대로이고_파일을_보내면_이미지를_바꾸며_지울_수_있다() throws Exception {
		String id = JsonPath.read(create(SLIDE, TestImages.png()).andReturn().getResponse().getContentAsString(),
				"$.data.id");
		String imageUrl = JsonPath.read(mockMvc.perform(get("/api/v1/admin/home/hero-slides"))
				.andReturn().getResponse().getContentAsString(), "$.data[0].imageUrl");

		mockMvc.perform(put("/api/v1/admin/home/hero-slides/{id}", id).contentType(MediaType.APPLICATION_JSON).content("""
				{"eyebrow":"NEW","title":["새 대표 문구"],"description":"새 상세 문구","destination":"/best"}
				"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.id").value(id))
				.andExpect(jsonPath("$.data.title[0]").value("새 대표 문구"))
				.andExpect(jsonPath("$.data.description").value("새 상세 문구"))
				.andExpect(jsonPath("$.data.destination").value("/best"))
				.andExpect(jsonPath("$.data.imageUrl").value(imageUrl));
		mockMvc.perform(multipart(HttpMethod.PUT, "/api/v1/admin/home/hero-slides/{id}", id)
						.file(jsonPart(SLIDE))
						.file(new MockMultipartFile("image", "hero.jpg", "image/jpeg", TestImages.jpeg())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.imageUrl").value(matchesPattern("/files/[0-9a-f-]{36}\\.jpg")))
				.andExpect(jsonPath("$.data.title[0]").value("가볍고 단단한"));

		mockMvc.perform(delete("/api/v1/admin/home/hero-slides/{id}", id)).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/admin/home/hero-slides")).andExpect(jsonPath("$.data.length()").value(0));
		mockMvc.perform(delete("/api/v1/admin/home/hero-slides/{id}", id))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("HERO_SLIDE_NOT_FOUND"));
		mockMvc.perform(put("/api/v1/admin/home/hero-slides/{id}", "hero-missing")
						.contentType(MediaType.APPLICATION_JSON).content(SLIDE))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("HERO_SLIDE_NOT_FOUND"));
	}

	@Test
	void 잘못된_요청과_다섯_장을_넘는_등록은_거절하고_파일을_저장하지_않는다() throws Exception {
		long storedFiles = uploadedFileCount();
		create(SLIDE.replace("\"EVENT\"", "\" \""), TestImages.png())
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[0].field").value("eyebrow"));
		create(SLIDE.replace("/events/safety-shoes", "javascript:alert(1)"), TestImages.png())
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[0].field").value("destination"));
		create(SLIDE.replace("[\"가볍고 단단한\",\"안전화 기획전\"]", "[]"), TestImages.png())
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[0].field").value("title"));
		create(SLIDE, "<html>".getBytes(StandardCharsets.UTF_8))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_FILE"));
		mockMvc.perform(multipart("/api/v1/admin/home/hero-slides").file(jsonPart(SLIDE)))
				.andExpect(status().isBadRequest());
		assertThat(uploadedFileCount()).isEqualTo(storedFiles);

		for (int i = 0; i < 5; i++) {
			create(SLIDE, TestImages.png()).andExpect(status().isCreated());
		}
		long afterFive = uploadedFileCount();
		create(SLIDE, TestImages.png())
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("HERO_SLIDE_LIMIT_EXCEEDED"));
		assertThat(uploadedFileCount()).isEqualTo(afterFive);
	}

	@Test
	void 관리자만_쓸_수_있다() throws Exception {
		mockMvc.perform(get("/api/v1/admin/home/hero-slides").with(user("buyer").roles("USER")))
				.andExpect(status().isForbidden());
		mockMvc.perform(multipart("/api/v1/admin/home/hero-slides").file(jsonPart(SLIDE))
						.file(new MockMultipartFile("image", "hero.png", "image/png", TestImages.png()))
						.with(anonymous()))
				.andExpect(status().isUnauthorized());
	}

	private ResultActions create(String request, byte[] image) throws Exception {
		return mockMvc.perform(multipart("/api/v1/admin/home/hero-slides")
				.file(jsonPart(request))
				.file(new MockMultipartFile("image", "hero.png", "image/png", image)));
	}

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
}
