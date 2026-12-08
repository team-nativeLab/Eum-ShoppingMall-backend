package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.product.repository.BrandRepository;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

/** 브랜드 목록·상세·대표 브랜드와 관리자 브랜드 관리. 따로 표시하지 않은 테스트는 관리자 권한으로 호출한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(roles = "ADMIN")
class BrandApiTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private BrandRepository brandRepository;

	@Autowired
	private EntityManager entityManager;

	@Test
	void 보이는_브랜드만_정렬_순서대로_보여_주고_고객에게_보이는_상품_수를_센다() throws Exception {
		create(brand("세이프가드", true, false, 2)).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.visible").value(true));
		create(brand("워크핏", true, false, 1));
		long hiddenId = idOf(create(brand("숨긴 브랜드", false, false, 0)));
		insertProduct("ABS 안전모", "세이프가드", "ON_SALE");
		insertProduct("통풍형 안전모", "세이프가드", "SOLD_OUT");
		insertProduct("숨긴 안전모", "세이프가드", "HIDDEN");

		mockMvc.perform(get("/api/v1/brands").with(request -> request))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(2))
				.andExpect(jsonPath("$.data[0].name").value("워크핏"))
				.andExpect(jsonPath("$.data[0].productCount").value(0))
				.andExpect(jsonPath("$.data[1].name").value("세이프가드"))
				.andExpect(jsonPath("$.data[1].productCount").value(2))
				.andExpect(jsonPath("$.data[1].tagline").value("현장의 안전을 지킵니다"));
		mockMvc.perform(get("/api/v1/brands/{id}", hiddenId))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("BRAND_NOT_FOUND"));
		// 관리자 목록에는 숨긴 브랜드도 있다.
		mockMvc.perform(get("/api/v1/admin/brands"))
				.andExpect(jsonPath("$.data.length()").value(3));
	}

	@Test
	@WithAnonymousUser
	void 비회원도_브랜드_상세와_대표_브랜드를_본다() throws Exception {
		jdbcTemplate.update("""
				insert into brand (name, english_name, tagline, main_field, origin_country, certification, story_title,
				                   story_body, visible, featured, sort_order, created_at, updated_at)
				values ('하이세이프', 'HighSafe', '추락 방지 전문', '추락 방지', '대한민국', 'KCs 인증', '우리 이야기',
				        '1998년 시작', true, true, 0, now(), now())
				""");
		Long id = jdbcTemplate.queryForObject("select id from brand where name = '하이세이프'", Long.class);

		// 2-4: 대표 브랜드는 배열로 준다.
		mockMvc.perform(get("/api/v1/brands/featured"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].id").value(id))
				.andExpect(jsonPath("$.data[0].story.title").value("우리 이야기"));
		mockMvc.perform(get("/api/v1/brands/{id}", id))
				.andExpect(jsonPath("$.data.englishName").value("HighSafe"))
				.andExpect(jsonPath("$.data.mainField").value("추락 방지"))
				.andExpect(jsonPath("$.data.originCountry").value("대한민국"))
				// #214 전에 등록한 브랜드는 대표 색상과 이미지 표시 방식이 기본값이다.
				.andExpect(jsonPath("$.data.accentColor").value("#2F6F62"))
				.andExpect(jsonPath("$.data.logoSettings.fit").value("contain"))
				.andExpect(jsonPath("$.data.logoSettings.width").value(240))
				.andExpect(jsonPath("$.data.coverSettings.fit").value("cover"))
				.andExpect(jsonPath("$.data.coverSettings.height").value(704));
		mockMvc.perform(post("/api/v1/admin/brands").contentType(MediaType.APPLICATION_JSON)
						.content(brand("무단", true, false, 0)))
				.andExpect(status().isUnauthorized());
	}

	@Test
	@WithAnonymousUser
	void 대표_브랜드가_없으면_로그인_없이_불러도_data를_null이_아닌_빈_배열로_보낸다() throws Exception {
		// 대표로 지정했지만 숨긴 브랜드와, 보이지만 대표가 아닌 브랜드만 있다(#263, 2-4).
		insertBrand("숨긴 대표 브랜드", false, true);
		insertBrand("워크핏", true, false);

		mockMvc.perform(get("/api/v1/brands/featured"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$", hasKey("data")))
				.andExpect(jsonPath("$.data").isArray())
				.andExpect(jsonPath("$.data.length()").value(0));
	}

	@Test
	@WithAnonymousUser
	void 대표_브랜드가_여럿이면_정렬_순서대로_모두_준다() throws Exception {
		jdbcTemplate.update("""
				insert into brand (name, visible, featured, sort_order, created_at, updated_at)
				values ('둘째', true, true, 20, now(), now()), ('첫째', true, true, 10, now(), now()),
				       ('숨김', false, true, 0, now(), now())
				""");

		mockMvc.perform(get("/api/v1/brands/featured"))
				.andExpect(jsonPath("$.data.length()").value(2))
				.andExpect(jsonPath("$.data[0].name").value("첫째"))
				.andExpect(jsonPath("$.data[1].name").value("둘째"));
	}

	@Test
	void 돌려줄_값이_없는_API도_성공하면_data가_null이고_실패_응답에는_data가_없다() throws Exception {
		long id = idOf(create(brand("숨긴 브랜드", false, false, 0)));

		mockMvc.perform(get("/api/v1/brands/{id}", id).with(anonymous()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$", not(hasKey("data"))));
		// ApiResponseVoid(삭제 등)
		mockMvc.perform(delete("/api/v1/admin/brands/{id}", id))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$", hasKey("data")))
				.andExpect(jsonPath("$.data").value(nullValue()));
	}

	@Test
	void 이름을_바꾸면_그_이름을_쓰던_상품의_브랜드도_바뀌고_같은_이름은_막는다() throws Exception {
		long brandId = idOf(create(brand("세이프가드", true, false, 0)));
		create(brand("워크핏", true, false, 0));
		long productId = insertProduct("ABS 안전모", "세이프가드", "ON_SALE");

		mockMvc.perform(put("/api/v1/admin/brands/{id}", brandId).contentType(MediaType.APPLICATION_JSON)
						.content(brand("SafeGuard", true, true, 0)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.name").value("SafeGuard"))
				.andExpect(jsonPath("$.data.featured").value(true))
				.andExpect(jsonPath("$.data.productCount").value(1));
		entityManager.clear();
		assertThat(jdbcTemplate.queryForObject("select brand from product where id = ?", String.class, productId))
				.isEqualTo("SafeGuard");

		mockMvc.perform(put("/api/v1/admin/brands/{id}", brandId).contentType(MediaType.APPLICATION_JSON)
						.content(brand("워크핏", true, false, 0)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("BRAND_NAME_DUPLICATED"));
		create(brand("SafeGuard", true, false, 0)).andExpect(status().isConflict());

		// 브랜드 소개를 지워도 상품의 브랜드 값은 그대로다.
		mockMvc.perform(delete("/api/v1/admin/brands/{id}", brandId)).andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForObject("select brand from product where id = ?", String.class, productId))
				.isEqualTo("SafeGuard");
	}

	@Test
	void 이미지는_업로드한_주소만_받고_참조_없는_이미지_정리가_지우지_않게_알린다() throws Exception {
		create("""
				{"name":"외부 로고","logoUrl":"https://evil.example/logo.png"}
				""").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_IMAGE_URL"));
		create("""
				{"name":"사인랩","logoUrl":"/files/brand-logo.png","coverImageUrl":"/files/brand-cover.png"}
				""").andExpect(status().isCreated());

		entityManager.flush();
		assertThat(brandRepository.findAllImageUrls())
				.contains("/files/brand-logo.png", "/files/brand-cover.png");
	}

	@Test
	void 대표_색상과_로고_커버_표시_방식을_저장하고_고객_목록과_상세에_내려준다() throws Exception {
		long id = idOf(create("""
				{"name":"세이프가드","accentColor":"#1a2b3c",
				 "logoSettings":{"fit":"cover","width":320,"height":160},
				 "coverSettings":{"fit":"contain","width":1600,"height":960}}
				""")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.accentColor").value("#1A2B3C"))
				.andExpect(jsonPath("$.data.logoSettings.fit").value("cover"))
				.andExpect(jsonPath("$.data.coverSettings.width").value(1600)));

		mockMvc.perform(get("/api/v1/brands"))
				.andExpect(jsonPath("$.data[0].accentColor").value("#1A2B3C"))
				.andExpect(jsonPath("$.data[0].logoSettings.width").value(320))
				.andExpect(jsonPath("$.data[0].logoSettings.height").value(160))
				.andExpect(jsonPath("$.data[0].coverSettings").doesNotExist());
		mockMvc.perform(get("/api/v1/brands/{id}", id))
				.andExpect(jsonPath("$.data.coverSettings.fit").value("contain"))
				.andExpect(jsonPath("$.data.coverSettings.height").value(960));

		// 수정도 모든 값을 보내므로, 보내지 않으면 기본값으로 돌아간다.
		mockMvc.perform(put("/api/v1/admin/brands/{id}", id).contentType(MediaType.APPLICATION_JSON)
						.content(brand("세이프가드", true, false, 0)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.accentColor").value("#2F6F62"))
				.andExpect(jsonPath("$.data.logoSettings.fit").value("contain"))
				.andExpect(jsonPath("$.data.logoSettings.height").value(96))
				.andExpect(jsonPath("$.data.coverSettings.width").value(1200));
	}

	@Test
	void 대표_색상_형식이나_표시_방식이_범위를_벗어나면_거절한다() throws Exception {
		for (String invalid : new String[] { "\"accentColor\":\"#12345\"", "\"accentColor\":\"red\"",
				"\"accentColor\":\"\"", "\"logoSettings\":{\"fit\":\"cover\",\"width\":321,\"height\":96}",
				"\"logoSettings\":{\"fit\":\"cover\",\"width\":240,\"height\":161}",
				"\"logoSettings\":{\"fit\":\"cover\",\"width\":23,\"height\":96}",
				"\"logoSettings\":{\"fit\":\"fill\",\"width\":240,\"height\":96}",
				"\"logoSettings\":{\"width\":240,\"height\":96}",
				"\"coverSettings\":{\"fit\":\"cover\",\"width\":1601,\"height\":704}",
				"\"coverSettings\":{\"fit\":\"cover\",\"width\":1200,\"height\":961}" }) {
			create("{\"name\":\"세이프가드\"," + invalid + "}")
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		}
		mockMvc.perform(get("/api/v1/admin/brands")).andExpect(jsonPath("$.data.length()").value(0));
	}

	private ResultActions create(String body) throws Exception {
		return mockMvc.perform(post("/api/v1/admin/brands").contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static String brand(String name, boolean visible, boolean featured, int sortOrder) {
		return """
				{"name":"%s","tagline":"현장의 안전을 지킵니다","visible":%s,"featured":%s,"sortOrder":%d}
				""".formatted(name, visible, featured, sortOrder);
	}

	private static long idOf(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.data.id"))
				.longValue();
	}

	private void insertBrand(String name, boolean visible, boolean featured) {
		jdbcTemplate.update("""
				insert into brand (name, visible, featured, sort_order, created_at, updated_at)
				values (?, ?, ?, 0, now(), now())
				""", name, visible, featured);
	}

	private long insertProduct(String name, String brand, String status) {
		jdbcTemplate.update("""
				insert into product (name, brand, base_price, price_visible, status, created_at, updated_at)
				values (?, ?, 10000, true, ?, now(), now())
				""", name, brand, status);
		return jdbcTemplate.queryForObject("select id from product where name = ?", Long.class, name);
	}
}
