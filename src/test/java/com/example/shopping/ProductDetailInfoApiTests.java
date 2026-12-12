package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.product.repository.ProductRepository;
import com.example.shopping.support.TestImages;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

/**
 * 상품 상세 화면 정보(갤러리·사양·모델명·요약·원산지·배송 예정·설명 서식·상품 코드). 관리자 권한으로 호출한다.
 * 이미지는 multipart의 images 파일로 받는다(#285).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(roles = "ADMIN")
class ProductDetailInfoApiTests {

	private static final String PRODUCT = """
			{"name":"ABS 안전모","basePrice":30000,"description":"**충격 흡수** 내피","descriptionFormat":"RICH_V1",
			 "skus":[{"optionName":"흰색","price":30000,"stock":10}],
			 "productCode":"PRD-1001","modelName":"SG-H100","summary":"현장 표준 안전모",
			 "countryOfOrigin":"대한민국","shippingEstimate":"평일 기준 2~3일 이내 출고",
			 "specifications":[{"label":"재질","value":"ABS"},{"label":"중량","value":"420g"}]}
			""";
	private static final String UPLOADED = "/files/[0-9a-f-]{36}\\.";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private EntityManager entityManager;

	@Test
	void 관리자가_저장한_상세_정보와_이미지가_고객_상품_상세에_순서대로_나온다() throws Exception {
		String body = create(PRODUCT, image("front.png", TestImages.png()), image("side.jpg", TestImages.jpeg()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.productCode").value("PRD-1001"))
				.andExpect(jsonPath("$.data.imageUrl").value(matchesPattern(UPLOADED + "png")))
				.andExpect(jsonPath("$.data.images[1].url").value(matchesPattern(UPLOADED + "jpg")))
				.andExpect(jsonPath("$.data.images[1].alt").value(""))
				.andReturn().getResponse().getContentAsString();
		long id = ((Number) JsonPath.read(body, "$.data.id")).longValue();
		List<String> urls = JsonPath.read(body, "$.data.images[*].url");

		mockMvc.perform(get("/api/v1/products/{id}", id).with(anonymous()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.modelName").value("SG-H100"))
				.andExpect(jsonPath("$.data.summary").value("현장 표준 안전모"))
				.andExpect(jsonPath("$.data.countryOfOrigin").value("대한민국"))
				.andExpect(jsonPath("$.data.shippingEstimate").value("평일 기준 2~3일 이내 출고"))
				.andExpect(jsonPath("$.data.descriptionFormat").value("RICH_V1"))
				.andExpect(jsonPath("$.data.imageUrl").value(urls.get(0)))
				.andExpect(jsonPath("$.data.images[*].url").value(contains(urls.get(0), urls.get(1))))
				.andExpect(jsonPath("$.data.specifications[*].label").value(contains("재질", "중량")))
				.andExpect(jsonPath("$.data.specifications[1].value").value("420g"))
				// 상품 코드는 관리용이라 고객 응답에 없다.
				.andExpect(jsonPath("$.data.productCode").doesNotExist());
		mockMvc.perform(get("/api/v1/admin/products").param("keyword", "ABS"))
				.andExpect(jsonPath("$.data.content[0].productCode").value("PRD-1001"));
		// 저장한 파일은 응답 주소로 내려받을 수 있다.
		mockMvc.perform(get(urls.get(0)).with(anonymous())).andExpect(status().isOk());
	}

	@Test
	void 수정은_보낸_항목만_바꾸고_이미지_파일을_보내면_갤러리를_통째로_바꾼다() throws Exception {
		long id = idOf(create(PRODUCT, image("front.png", TestImages.png()), image("side.png", TestImages.png())));

		String newImage = JsonPath.read(update(id, """
				{"modelName":""}
				""", image("new.jpg", TestImages.jpeg()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.modelName").doesNotExist())
				.andExpect(jsonPath("$.data.imageUrl").value(matchesPattern(UPLOADED + "jpg")))
				.andExpect(jsonPath("$.data.images.length()").value(1))
				// 보내지 않은 사양·요약은 그대로다.
				.andExpect(jsonPath("$.data.specifications.length()").value(2))
				.andExpect(jsonPath("$.data.summary").value("현장 표준 안전모"))
				.andReturn().getResponse().getContentAsString(), "$.data.imageUrl");

		// 파일을 보내지 않으면(JSON 또는 파일 없는 multipart) 이미지는 그대로다.
		update(id, """
				{"specifications":[],"descriptionFormat":"PLAIN"}
				""")
				.andExpect(jsonPath("$.data.imageUrl").value(newImage))
				.andExpect(jsonPath("$.data.images.length()").value(1))
				.andExpect(jsonPath("$.data.specifications.length()").value(0))
				.andExpect(jsonPath("$.data.descriptionFormat").value("PLAIN"));
		mockMvc.perform(patch("/api/v1/admin/products/{id}", id).contentType(MediaType.APPLICATION_JSON)
						.content("{\"summary\":\"가벼운 안전모\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.imageUrl").value(newImage))
				.andExpect(jsonPath("$.data.summary").value("가벼운 안전모"));
	}

	@Test
	void 겹치는_상품_코드와_형식이_틀린_상세_정보와_너무_많은_이미지는_거절한다() throws Exception {
		long id = idOf(create(PRODUCT));

		create(PRODUCT.replace("ABS 안전모", "다른 안전모"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PRODUCT_CODE_DUPLICATED"));
		long other = idOf(create(PRODUCT.replace("PRD-1001", "PRD-3003")));
		update(other, "{\"productCode\":\"PRD-1001\"}")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PRODUCT_CODE_DUPLICATED"));
		// 자기 코드를 그대로 보내는 것은 괜찮다.
		update(id, "{\"productCode\":\"PRD-1001\"}").andExpect(status().isOk());

		MockMultipartFile[] eleven = new MockMultipartFile[11];
		for (int i = 0; i < eleven.length; i++) {
			eleven[i] = image("p" + i + ".png", TestImages.png());
		}
		update(id, "{}", eleven)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PRODUCT_IMAGE_LIMIT_EXCEEDED"));
		for (String body : new String[] {
				"{\"specifications\":[{\"label\":\" \",\"value\":\"ABS\"}]}",
				"{\"productCode\":\"코드 1\"}",
				"{\"descriptionFormat\":\"HTML\"}" }) {
			update(id, body).andExpect(status().isBadRequest());
		}
	}

	@Test
	void 갤러리_이미지는_참조_없는_이미지_정리가_지우지_않게_알린다() throws Exception {
		List<String> urls = JsonPath.read(create(PRODUCT, image("front.png", TestImages.png()),
				image("side.png", TestImages.png())).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString(), "$.data.images[*].url");
		entityManager.flush();

		assertThat(productRepository.findAllImageUrls()).containsAll(urls);
	}

	/** 이미지가 있으면 multipart(request JSON + images 파일), 없으면 JSON 본문으로 등록한다. */
	private ResultActions create(String body, MockMultipartFile... images) throws Exception {
		if (images.length == 0) {
			return mockMvc.perform(post("/api/v1/admin/products").contentType(MediaType.APPLICATION_JSON)
					.content(body));
		}
		MockMultipartHttpServletRequestBuilder request = multipart("/api/v1/admin/products").file(json(body));
		for (MockMultipartFile image : images) {
			request.file(image);
		}
		return mockMvc.perform(request);
	}

	private ResultActions update(long id, String body, MockMultipartFile... images) throws Exception {
		if (images.length == 0) {
			return mockMvc.perform(patch("/api/v1/admin/products/{id}", id).contentType(MediaType.APPLICATION_JSON)
					.content(body));
		}
		MockMultipartHttpServletRequestBuilder request = multipart(HttpMethod.PATCH, "/api/v1/admin/products/{id}", id)
				.file(json(body));
		for (MockMultipartFile image : images) {
			request.file(image);
		}
		return mockMvc.perform(request);
	}

	private static MockMultipartFile json(String body) {
		return new MockMultipartFile("request", "", MediaType.APPLICATION_JSON_VALUE,
				body.getBytes(StandardCharsets.UTF_8));
	}

	private static MockMultipartFile image(String name, byte[] content) {
		return new MockMultipartFile("images", name, "image/png", content);
	}

	private static long idOf(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.data.id"))
				.longValue();
	}
}
