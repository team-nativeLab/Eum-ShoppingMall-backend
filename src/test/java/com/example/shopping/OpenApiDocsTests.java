package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import io.swagger.v3.oas.annotations.media.Schema;

/** API 문서(springdoc). 문서를 켠 설정으로 띄워 웹·앱·관리자 그룹, 인증 표시, 실패 응답, 태그·요약, 필드·파라미터 설명을 확인한다. */
@SpringBootTest(properties = { "springdoc.api-docs.enabled=true", "springdoc.swagger-ui.enabled=true" })
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenApiDocsTests {

	private static final List<String> GROUPS = List.of("web", "app", "admin");
	private static final List<String> METHODS = List.of("get", "post", "put", "patch", "delete");

	@Autowired
	private MockMvc mockMvc;

	@Test
	void 로그인이_필요한_API는_Bearer_토큰을_요구하고_공개_API는_ApiPolicy대로_표시한다() throws Exception {
		mockMvc.perform(get("/v3/api-docs/web"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.components.securitySchemes.accessToken.scheme").value("bearer"))
				.andExpect(jsonPath("$.components.securitySchemes.accessToken.bearerFormat").value("JWT"))
				.andExpect(jsonPath("$.security[0].accessToken").isArray())
				// 인증 API는 토큰을 읽지 않는다.
				.andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.security").isEmpty())
				// 공개 조회는 토큰을 고를 수 있다(없음 또는 accessToken).
				.andExpect(jsonPath("$.paths['/api/v1/products/{productId}'].get.security.length()").value(2))
				.andExpect(jsonPath("$.paths['/api/v1/products/{productId}'].get.security[1].accessToken").isArray())
				// 같은 경로라도 POST(공개 접수)와 GET(내 내역, 로그인 필요)이 다르다.
				.andExpect(jsonPath("$.paths['/api/v1/quotes'].post.security.length()").value(2))
				.andExpect(jsonPath("$.paths['/api/v1/quotes'].get.security").doesNotExist())
				.andExpect(jsonPath("$.paths['/api/v1/me'].get.security").doesNotExist());
	}

	@Test
	void 웹_앱_관리자_API를_나눠_보여_주고_그룹마다_로그인_방법을_안내한다() throws Exception {
		Map<String, Object> web = paths("web");
		Map<String, Object> app = paths("app");
		Map<String, Object> admin = paths("admin");

		// 웹은 쿠키로 Refresh 토큰을 주고받는 웹 로그인을, 앱은 앱 전용 API를 쓴다. 상품 등 나머지는 함께 쓴다.
		assertThat(web).containsKeys("/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/signup",
				"/api/v1/products")
				.doesNotContainKeys("/api/v1/app/auth/login", "/api/v1/app/config", "/api/v1/admin/products");
		assertThat(app).containsKeys("/api/v1/app/auth/login", "/api/v1/app/auth/refresh", "/api/v1/app/auth/logout",
				"/api/v1/app/config", "/api/v1/auth/signup", "/api/v1/products")
				.doesNotContainKeys("/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout",
						"/api/v1/admin/products");
		assertThat(admin).containsKeys("/api/v1/admin/products", "/api/v1/admin/auth/refresh", "/api/v1/uploads")
				.doesNotContainKeys("/api/v1/products");

		mockMvc.perform(get("/v3/api-docs/web"))
				.andExpect(jsonPath("$.info.title").value("이음 쇼핑몰 웹 API"))
				.andExpect(jsonPath("$.info.description").value(containsString("refresh_token")));
		mockMvc.perform(get("/v3/api-docs/app"))
				.andExpect(jsonPath("$.info.description").value(containsString("/api/v1/app/auth/login")))
				.andExpect(jsonPath("$.info.description").value(containsString("Keychain")));
		mockMvc.perform(get("/v3/api-docs/admin"))
				.andExpect(jsonPath("$.info.description").value(containsString("admin_refresh_token")))
				// 오류 코드 표는 ErrorCode에서 만든다.
				.andExpect(jsonPath("$.info.description").value(containsString("| `LOGIN_LOCKED` | 429 |")));
		mockMvc.perform(get("/v3/api-docs/swagger-config"))
				.andExpect(jsonPath("$.urls[*].name").value(containsInAnyOrder("웹 API", "앱 API", "관리자 API")));
		mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
	}

	@Test
	void API마다_일어날_수_있는_실패_응답을_적는다() throws Exception {
		mockMvc.perform(get("/v3/api-docs/web"))
				.andExpect(jsonPath("$.components.schemas.ErrorResponse.properties.code").exists())
				// 토큰이 필요한 API는 401
				.andExpect(jsonPath("$.paths['/api/v1/me'].get.responses['401'].content['application/json'].schema['$ref']")
						.value("#/components/schemas/ErrorResponse"))
				.andExpect(jsonPath("$.paths['/api/v1/me'].get.responses['401'].content['application/json'].example.code")
						.value("UNAUTHORIZED"))
				// 토큰을 읽지 않는 로그인은 401 대신 입력 오류(400)와 요청 제한(429, Retry-After)
				.andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.responses['401']").doesNotExist())
				.andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.responses['400']").exists())
				.andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.responses['429'].headers['Retry-After']").exists())
				// 대상 ID가 있는 경로는 404
				.andExpect(jsonPath("$.paths['/api/v1/products/{productId}'].get.responses['404']").exists())
				// 본문 형식은 */* 대신 application/json
				.andExpect(jsonPath("$.paths['/api/v1/me'].get.responses['200'].content['application/json']").exists());
		mockMvc.perform(get("/v3/api-docs/admin"))
				.andExpect(jsonPath("$.paths['/api/v1/admin/products'].get.responses['403'].content['application/json'].example.code")
						.value("FORBIDDEN"))
				.andExpect(jsonPath("$.paths['/api/v1/admin/auth/refresh'].post.responses['403']").doesNotExist());
	}

	/** 새 API를 추가하면 컨트롤러에 @Tag(한국어 이름)와 클래스 Javadoc(태그 설명)을 달고 메서드에 Javadoc을 적는다. */
	@Test
	void 모든_API에_한국어_태그와_요약이_있고_모든_태그에_설명이_있다() throws Exception {
		List<String> missing = new ArrayList<>();
		for (String group : GROUPS) {
			String json = mockMvc.perform(get("/v3/api-docs/{group}", group)).andReturn().getResponse()
					.getContentAsString();
			Map<String, Map<String, Map<String, Object>>> paths = JsonPath.read(json, "$.paths");
			paths.forEach((path, item) -> item.forEach((method, operation) -> {
				if (!METHODS.contains(method)) {
					return;
				}
				@SuppressWarnings("unchecked")
				List<String> tags = (List<String>) operation.get("tags");
				boolean koreanTag = tags != null && tags.stream().anyMatch(tag -> tag.matches(".*[가-힣].*"));
				Object summary = operation.get("summary");
				if (!koreanTag || summary == null || summary.toString().isBlank()) {
					missing.add(group + " " + method.toUpperCase() + " " + path + " tags=" + tags + " summary=" + summary);
				}
			}));
			List<Map<String, Object>> tags = JsonPath.read(json, "$.tags");
			tags.stream()
					.filter(tag -> tag.get("description") == null || tag.get("description").toString().isBlank())
					.forEach(tag -> missing.add(group + " 태그 설명 없음: " + tag.get("name")));
		}
		assertThat(missing).isEmpty();
	}

	/** 화면을 만들 때 자주 묻는 규칙(가격·옵션·상태·취소·배송)과 서버에 없는 기능을 그룹 문서 첫 화면에 적는다(#233). */
	@Test
	void 그룹_문서_첫_화면에_화면_연동_안내와_서버에_없는_기능을_적는다() throws Exception {
		for (String group : List.of("web", "app")) {
			mockMvc.perform(get("/v3/api-docs/{group}", group))
					.andExpect(jsonPath("$.info.description").value(containsString("화면 연동 안내 (고객)")))
					.andExpect(jsonPath("$.info.description").value(containsString("collection=discounted")))
					.andExpect(jsonPath("$.info.description").value(containsString("서버에 없는 기능")));
		}
		mockMvc.perform(get("/v3/api-docs/admin"))
				.andExpect(jsonPath("$.info.description").value(containsString("화면 연동 안내 (관리자)")))
				.andExpect(jsonPath("$.info.description").value(containsString("숨김이면서 품절")))
				// 상품 편집·설정 화면의 배송 필드 중 서버에 없는 값(#237)
				.andExpect(jsonPath("$.info.description").value(containsString("상품별 배송비와 배송 방식은 없습니다")))
				.andExpect(jsonPath("$.info.description").value(containsString("서버에 없는 기능")));
	}

	@Test
	void Javadoc을_요약과_설명으로_쓴다() throws Exception {
		mockMvc.perform(get("/v3/api-docs/web"))
				.andExpect(jsonPath("$.paths['/api/v1/products/suggestions'].get.summary")
						.value(startsWith("검색창 자동 완성")))
				.andExpect(jsonPath("$.paths['/api/v1/products/suggestions'].get.description")
						.value(containsString("로그인 없이 부를 수 있다")))
				.andExpect(jsonPath("$.tags[?(@.name == '배송지')].description")
						.value(org.hamcrest.Matchers.hasItem(containsString("주소록"))));
	}

	/**
	 * 새 필드를 추가하면 record Javadoc에 @param을, 경로·쿼리·헤더·쿠키 파라미터를 추가하면 컨트롤러 메서드 Javadoc에 @param을 적는다.
	 * 새 DTO에는 record Javadoc 첫 줄(스키마 설명)도 적는다.
	 */
	@Test
	@SuppressWarnings("unchecked")
	void 모든_스키마와_필드와_파라미터에_설명이_있다() throws Exception {
		List<String> missing = new ArrayList<>();
		for (String group : GROUPS) {
			String json = mockMvc.perform(get("/v3/api-docs/{group}", group)).andReturn().getResponse()
					.getContentAsString(StandardCharsets.UTF_8);
			Map<String, Map<String, Object>> schemas = JsonPath.read(json, "$.components.schemas");
			schemas.forEach((name, schema) -> {
				if (isBlank(schema.get("description"))) {
					missing.add(group + " 스키마 " + name);
				}
				Map<String, Map<String, Object>> properties = (Map<String, Map<String, Object>>) schema.get("properties");
				if (properties != null) {
					properties.forEach((property, spec) -> {
						if (isBlank(spec.get("description"))) {
							missing.add(group + " 필드 " + name + "." + property);
						}
					});
				}
			});
			Map<String, Map<String, Map<String, Object>>> paths = JsonPath.read(json, "$.paths");
			paths.forEach((path, item) -> item.forEach((method, operation) -> {
				List<Map<String, Object>> parameters = METHODS.contains(method)
						? (List<Map<String, Object>>) operation.get("parameters")
						: null;
				if (parameters != null) {
					parameters.stream()
							.filter(parameter -> isBlank(parameter.get("description")))
							.forEach(parameter -> missing.add(group + " 파라미터 " + method.toUpperCase() + " " + path + " "
									+ parameter.get("name")));
				}
			}));
		}
		assertThat(missing).isEmpty();
	}

	/**
	 * 문서의 스키마 이름은 클래스 이름(중첩 record는 안쪽 이름)이라, 이름이 같으면 한 스키마로 합쳐져 한쪽 필드가 다른 쪽 API에 보인다.
	 * 이름이 겹치는 중첩 record에는 @Schema(name = "...")로 고유한 이름을 붙인다.
	 */
	@Test
	void DTO_스키마_이름이_겹치지_않는다() throws Exception {
		ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
			@Override
			protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
				return beanDefinition.getMetadata().isIndependent();
			}
		};
		scanner.addIncludeFilter((reader, factory) -> {
			String className = reader.getClassMetadata().getClassName();
			return className.contains(".dto.") || className.contains(".global.response.");
		});
		Map<String, List<String>> classesBySchemaName = new TreeMap<>();
		for (BeanDefinition candidate : scanner.findCandidateComponents("com.example.shopping")) {
			Class<?> type = Class.forName(candidate.getBeanClassName());
			Schema schema = type.getAnnotation(Schema.class);
			String name = schema != null && !schema.name().isBlank() ? schema.name() : type.getSimpleName();
			classesBySchemaName.computeIfAbsent(name, key -> new ArrayList<>()).add(type.getName());
		}
		List<String> duplicated = classesBySchemaName.entrySet().stream()
				.filter(entry -> entry.getValue().size() > 1)
				.map(entry -> entry.getKey() + " " + entry.getValue())
				.toList();
		assertThat(classesBySchemaName).containsKeys("ApiResponse", "CartItemResponse", "OrderItemRequest");
		assertThat(duplicated).isEmpty();

		// 관리자 브랜드·팝업 응답이 각자의 필드로 보인다(예전에는 둘 다 Admin 스키마 하나로 합쳐졌다).
		mockMvc.perform(get("/v3/api-docs/admin"))
				.andExpect(jsonPath("$.components.schemas.BrandAdminResponse.properties.storyTitle").exists())
				.andExpect(jsonPath("$.components.schemas.PopupAdminResponse.properties.imageUrl").exists())
				.andExpect(jsonPath("$.components.schemas.Admin").doesNotExist());
	}

	private static boolean isBlank(Object value) {
		return value == null || value.toString().isBlank();
	}

	@Test
	@SuppressWarnings("unchecked")
	void 그룹_안내의_화면별_API_목록에_그룹의_모든_API가_있다() throws Exception {
		// 프론트가 화면에 맞는 API를 못 찾고 "API가 없다"고 하지 않도록, 새 API를 만들면 화면별 목록에도 적어야 한다(#243).
		for (String group : GROUPS) {
			String json = mockMvc.perform(get("/v3/api-docs/{group}", group)).andReturn().getResponse()
					.getContentAsString(StandardCharsets.UTF_8);
			String description = JsonPath.read(json, "$.info.description");
			Map<String, Map<String, Object>> paths = JsonPath.read(json, "$.paths");
			List<String> missing = new ArrayList<>();
			paths.forEach((path, operations) -> METHODS.stream()
					.filter(operations::containsKey)
					.map(method -> "`" + method.toUpperCase() + " " + path + "`")
					.filter(api -> !description.contains(api))
					.forEach(missing::add));
			assertThat(missing).as("%s 그룹 안내(OpenApiGuide)의 화면별 API 목록에 없는 API", group).isEmpty();
		}
	}

	@Test
	void 관리자_주문_상태_변경은_세_가지_상태만_받는다() throws Exception {
		mockMvc.perform(get("/v3/api-docs/admin"))
				.andExpect(jsonPath("$.components.schemas.AdminOrderUpdateRequest.properties.status.enum",
						containsInAnyOrder("PREPARING", "SHIPPED", "DELIVERED")));
	}

	@Test
	@SuppressWarnings("unchecked")
	void 설명에_null이_적힌_필드는_스키마_타입도_null을_허용한다() throws Exception {
		Map<String, Map<String, Object>> all = new TreeMap<>();
		for (String group : GROUPS) {
			String json = mockMvc.perform(get("/v3/api-docs/{group}", group)).andReturn().getResponse()
					.getContentAsString(StandardCharsets.UTF_8);
			Map<String, Map<String, Object>> schemas = JsonPath.read(json, "$.components.schemas");
			List<String> missing = new ArrayList<>();
			schemas.forEach((name, schema) -> {
				Map<String, Map<String, Object>> properties = (Map<String, Map<String, Object>>) schema.get("properties");
				if (properties == null) {
					return;
				}
				properties.forEach((property, definition) -> {
					all.put(name + "." + property, definition);
					Object description = definition.get("description");
					if (description != null && description.toString().contains("null") && !allowsNull(definition)) {
						missing.add(name + "." + property);
					}
				});
			});
			assertThat(missing).as("%s 그룹에서 설명에 null이 있는데 타입이 null을 허용하지 않는 필드", group).isEmpty();
		}
		// 프론트가 물어본 필드(#248)
		assertThat(List.of("ProductDetailResponse.categoryId", "ProductDetailResponse.brand", "ProductDetailResponse.imageUrl",
				"ProductDetailResponse.price", "ProductDetailResponse.listPrice", "ProductDetailResponse.rating",
				"BrandAdminResponse.englishName", "BrandAdminResponse.logoUrl", "BrandAdminResponse.tagline",
				"InquiryResponse.answer", "ProductQuestionResponse.content", "ProductQuestionResponse.answer",
				"ProductQuestionResponse.answeredAt", "ProductReviewResponse.adminReply",
				"ProductReviewResponse.adminRepliedAt", "OrderDetailResponse.payment"))
				.allSatisfy(field -> assertThat(all).hasEntrySatisfying(field,
						definition -> assertThat(allowsNull(definition)).as(field).isTrue()));
	}

	/** type: ["string", "null"] 이거나 anyOf에 {type: "null"}이 있으면 null을 허용한다. */
	private static boolean allowsNull(Map<String, Object> definition) {
		if (isNullType(definition.get("type"))) {
			return true;
		}
		return definition.get("anyOf") instanceof List<?> options
				&& options.stream().anyMatch(option -> option instanceof Map<?, ?> map && isNullType(map.get("type")));
	}

	private static boolean isNullType(Object type) {
		return "null".equals(type) || (type instanceof List<?> types && types.contains("null"));
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> paths(String group) throws Exception {
		String json = mockMvc.perform(get("/v3/api-docs/{group}", group)).andReturn().getResponse()
				.getContentAsString();
		return (Map<String, Object>) JsonPath.read(json, "$.paths");
	}
}
