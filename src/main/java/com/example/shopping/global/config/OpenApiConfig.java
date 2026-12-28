package com.example.shopping.global.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springdoc.core.models.GroupedOpenApi;
import org.springdoc.core.providers.JavadocProvider;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.Jwt;

import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.security.ApiPolicy;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;

/**
 * API 문서(springdoc, Swagger UI: /swagger-ui/index.html). API_DOCS_ENABLED=true일 때만 연다(기본 꺼짐).
 * 웹·앱·관리자는 로그인과 토큰을 주고받는 방식이 달라 문서를 그룹으로 나누고, 그룹마다 로그인 방법을 안내한다(OpenApiGuide).
 * 로그인이 필요한 API에는 Bearer 토큰 자물쇠를 달고, ApiPolicy의 공개 API는 토큰 없음(인증 API)이나 토큰 선택(공개 조회·접수)으로 표시한다.
 * 요약·설명은 컨트롤러와 DTO의 Javadoc에서 가져오고(therapi-runtime-javadoc), 태그 설명은 컨트롤러 클래스 Javadoc이다.
 */
@Configuration
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", havingValue = "true", matchIfMissing = true)
public class OpenApiConfig {

	/** 보안 스키마 이름. Swagger UI의 Authorize 창에 보인다. */
	static final String ACCESS_TOKEN = "accessToken";

	/** 실패 응답 스키마 이름 */
	static final String ERROR_RESPONSE = "ErrorResponse";

	/** 성공 응답 스키마 이름의 앞부분. springdoc은 ApiResponse<Detail>을 ApiResponseDetail로 적는다. */
	static final String SUCCESS_RESPONSE = "ApiResponse";

	/** API 설명(Javadoc)에 이 말이 있으면 200 응답의 data가 null일 수 있다(예: 대표 브랜드가 없을 때). */
	static final String NULLABLE_DATA_NOTE = "data가 null";

	private static final String SCHEMA_REF = "#/components/schemas/";

	/** @ApiErrorCodes의 코드를 실패 응답을 붙일 때(addErrorResponses)까지 담아 두는 확장 필드. 문서에는 남기지 않는다. */
	static final String ERROR_CODES = "x-error-codes";

	static final String NO_TOKEN_NOTE = "로그인 없이 부른다. Access 토큰을 읽지 않는다.";
	static final String OPTIONAL_TOKEN_NOTE = "로그인 없이 부를 수 있다. 토큰을 붙이면 로그인한 회원으로 처리한다.";

	/** 웹 전용: Refresh 토큰을 쿠키로 주고받는 웹 로그인·재발급·로그아웃. 앱은 앱 인증 API(/api/v1/app/auth)를 쓴다. */
	static final List<String> WEB_ONLY = List.of("/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout",
			"/api/v1/auth/social/**");

	/** 앱 전용: 앱 인증, 앱 구동 설정 */
	static final List<String> APP_ONLY = List.of("/api/v1/app/**");

	private static final String CUSTOMER_PATHS = "/api/v1/**";

	static {
		// 검색 조건·페이지를 개별 파라미터로 펼치면(springdoc.default-flat-param-object) 로그인 정보(@AuthenticationPrincipal Jwt)도
		// tokenValue 같은 쿼리 파라미터로 펼쳐진다. 요청 값이 아니므로 문서에서 뺀다.
		SpringDocUtils.getConfig().addRequestWrapperToIgnore(Jwt.class);
	}

	/** 태그 이름별 설명(컨트롤러 클래스 Javadoc). 그룹 문서를 만들 때 API마다 채운다. */
	private final Map<String, String> tagDescriptions = new ConcurrentHashMap<>();

	@Bean
	OpenAPI shoppingOpenApi() {
		return new OpenAPI()
				.info(info("이음 쇼핑몰 API", OpenApiGuide.describe(OpenApiGuide.ALL)))
				// 상대 주소라 프록시(HTTPS 종료) 뒤에서도 문서를 연 주소로 호출한다.
				.servers(List.of(new Server().url("/").description("이 서버")))
				.components(new Components()
						.addSecuritySchemes(ACCESS_TOKEN, new SecurityScheme()
								.type(SecurityScheme.Type.HTTP)
								.scheme("bearer")
								.bearerFormat("JWT")
								.description("로그인 응답의 accessToken(15분)")))
				.addSecurityItem(new SecurityRequirement().addList(ACCESS_TOKEN));
	}

	/** 고객 웹(Next.js). 관리자 API와 앱 전용 API는 뺀다. */
	@Bean
	GroupedOpenApi webApi() {
		return GroupedOpenApi.builder()
				.group("web")
				.displayName("웹 API")
				.pathsToMatch(CUSTOMER_PATHS)
				.pathsToExclude(paths(ApiPolicy.ADMIN_API, APP_ONLY))
				.addOpenApiCustomizer(openApi -> openApi.info(info("이음 쇼핑몰 웹 API",
						OpenApiGuide.describe(OpenApiGuide.WEB))))
				.build();
	}

	/** 모바일 앱. 관리자 API와 쿠키를 쓰는 웹 로그인·재발급·로그아웃은 뺀다. */
	@Bean
	GroupedOpenApi appApi() {
		return GroupedOpenApi.builder()
				.group("app")
				.displayName("앱 API")
				.pathsToMatch(CUSTOMER_PATHS)
				.pathsToExclude(paths(ApiPolicy.ADMIN_API, WEB_ONLY))
				.addOpenApiCustomizer(openApi -> openApi.info(info("이음 쇼핑몰 앱 API",
						OpenApiGuide.describe(OpenApiGuide.APP))))
				.build();
	}

	/** 관리자 화면(관리자 로그인과 이미지 업로드 포함) */
	@Bean
	GroupedOpenApi adminApi() {
		return GroupedOpenApi.builder()
				.group("admin")
				.displayName("관리자 API")
				.pathsToMatch(paths(ApiPolicy.ADMIN_API))
				.addOpenApiCustomizer(openApi -> openApi.info(info("이음 쇼핑몰 관리자 API",
						OpenApiGuide.describe(OpenApiGuide.ADMIN))))
				.build();
	}

	/** 컨트롤러 메서드의 @ApiErrorCodes를 API에 담아 둔다. 실패 응답은 공통 응답과 함께 addErrorResponses가 만든다(#265). */
	@Bean
	GlobalOperationCustomizer errorCodeCollector() {
		return (operation, handlerMethod) -> {
			ApiErrorCodes declared = handlerMethod.getMethodAnnotation(ApiErrorCodes.class);
			if (declared != null) {
				operation.addExtension(ERROR_CODES, List.of(declared.value()));
			}
			return operation;
		};
	}

	/** 태그 설명으로 쓸 컨트롤러 클래스 Javadoc을 모은다. 모든 그룹에 적용한다. */
	@Bean
	GlobalOperationCustomizer tagDescriptionCollector(ObjectProvider<JavadocProvider> javadocProvider) {
		return (operation, handlerMethod) -> {
			JavadocProvider provider = javadocProvider.getIfAvailable();
			if (provider != null && operation.getTags() != null) {
				String description = provider.getClassJavadoc(handlerMethod.getBeanType());
				if (description != null && !description.isBlank()) {
					operation.getTags().forEach(tag -> tagDescriptions.putIfAbsent(tag, description.strip()));
				}
			}
			return operation;
		};
	}

	/** 공개 API 표시, 실패 응답, 태그 설명을 붙인다. 모든 그룹에 적용한다. */
	@Bean
	GlobalOpenApiCustomizer apiDocsCustomizer() {
		return openApi -> {
			if (openApi.getPaths() == null) {
				return;
			}
			TreeSet<String> usedTags = new TreeSet<>();
			openApi.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
				markAccess(method.name(), path, operation);
				addErrorResponses(method.name(), path, operation);
				describePaging(operation);
				if (operation.getTags() != null) {
					usedTags.addAll(operation.getTags());
				}
			}));
			openApi.setTags(usedTags.stream()
					.map(name -> new Tag().name(name).description(tagDescriptions.get(name)))
					.toList());
			// 그룹 문서는 공통 OpenAPI의 스키마를 물려받지 않으므로, 실패 응답이 가리키는 스키마를 그룹마다 넣는다.
			if (openApi.getComponents() == null) {
				openApi.setComponents(new Components());
			}
			openApi.getComponents().addSchemas(ERROR_RESPONSE, errorResponseSchema());
			markNullable(openApi.getComponents().getSchemas());
			markNullableData(openApi);
		};
	}

	/** springdoc이 영어로 넣는 page·size 설명을 서버의 실제 규칙으로 바꾼다. 최대 개수는 WebConfig의 maxPageSize다(#307). */
	private static void describePaging(Operation operation) {
		if (operation.getParameters() == null) {
			return;
		}
		operation.getParameters().forEach(parameter -> {
			if ("Zero-based page index (0..N)".equals(parameter.getDescription())) {
				parameter.setDescription("페이지 번호. 0부터");
			} else if ("The size of the page to be returned".equals(parameter.getDescription())) {
				parameter.setDescription("한 페이지 개수. 최대 100이고, 더 크게 보내면 100으로 처리한다.");
			}
		});
	}

	/**
	 * 설명에 "없으면 null"처럼 null이 적힌 필드는 OpenAPI 3.1 타입에도 null을 넣는다(#248). 설명과 타입이 어긋나면
	 * 프론트가 생성한 타입이 실제 응답과 달라진다. 다른 스키마를 가리키는 필드는 그 스키마와 null 중 하나(anyOf)로 바꾼다.
	 */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	static void markNullable(Map<String, Schema> schemas) {
		if (schemas == null) {
			return;
		}
		for (Schema<?> schema : schemas.values()) {
			Map<String, Schema> properties = schema.getProperties();
			if (properties != null) {
				properties.replaceAll((name, property) -> nullableIfDescribed(property));
			}
		}
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	private static Schema nullableIfDescribed(Schema property) {
		String description = property.getDescription();
		if (description == null || !description.contains("null")) {
			return property;
		}
		if (property.get$ref() != null) {
			Schema reference = new Schema<>();
			reference.set$ref(property.get$ref());
			Schema nullType = new Schema<>();
			nullType.addType("null");
			Schema nullable = new Schema<>();
			nullable.setDescription(description);
			nullable.setAnyOf(List.of(reference, nullType));
			return nullable;
		}
		Set<String> types = new LinkedHashSet<>();
		if (property.getTypes() != null) {
			types.addAll(property.getTypes());
		} else if (property.getType() != null) {
			types.add(property.getType());
		}
		if (!types.isEmpty()) {
			types.add("null");
			property.setTypes(types);
		}
		return property;
	}

	/**
	 * 성공 응답은 값이 없어도 data를 null로 보낸다(ApiResponseJacksonModule, #263). 돌려줄 값이 없는 API(ApiResponseVoid)의
	 * data는 늘 null이고, 설명에 "data가 null"이 적힌 API(예: 대표 브랜드)는 200 응답의 data가 null일 수 있다.
	 * 응답 스키마(예: ApiResponseDetail)는 값이 늘 있는 API(브랜드 상세)와 함께 쓰므로 고치지 않고, data만 null을 허용하는
	 * 스키마(ApiResponseNullableDetail)를 따로 만들어 가리킨다.
	 */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	static void markNullableData(OpenAPI openApi) {
		Map<String, Schema> schemas = openApi.getComponents().getSchemas();
		if (schemas == null) {
			return;
		}
		Schema voidResponse = schemas.get(SUCCESS_RESPONSE + "Void");
		if (voidResponse != null && voidResponse.getProperties() != null) {
			Schema alwaysNull = new Schema<>();
			alwaysNull.addType("null");
			alwaysNull.setDescription("돌려줄 값이 없어 늘 null이다.");
			voidResponse.getProperties().put("data", alwaysNull);
		}
		openApi.getPaths().values().forEach(item -> item.readOperations().forEach(operation -> {
			MediaType ok = okJson(operation);
			if (operation.getDescription() == null || !operation.getDescription().contains(NULLABLE_DATA_NOTE)
					|| ok == null || ok.getSchema() == null || ok.getSchema().get$ref() == null) {
				return;
			}
			String name = ok.getSchema().get$ref().substring(SCHEMA_REF.length());
			Schema response = schemas.get(name);
			// 이미 바꾼 응답(같은 문서를 다시 만들 때)이거나 성공 응답 스키마가 아니면 그대로 둔다.
			if (response == null || response.getProperties() == null || !response.getProperties().containsKey("data")
					|| !name.startsWith(SUCCESS_RESPONSE) || name.startsWith(SUCCESS_RESPONSE + "Nullable")) {
				return;
			}
			String nullableName = SUCCESS_RESPONSE + "Nullable" + name.substring(SUCCESS_RESPONSE.length());
			schemas.computeIfAbsent(nullableName, key -> nullableData(response));
			ok.setSchema(new Schema<>().$ref(SCHEMA_REF + nullableName));
		}));
	}

	/** 성공 응답 스키마를 본뜨되 data는 null을 허용하고, 성공 응답에 늘 있는 필드를 required로 적는다. */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	private static Schema nullableData(Schema response) {
		Schema original = (Schema) response.getProperties().get("data");
		Schema data = new Schema<>();
		data.set$ref(original.get$ref());
		if (original.getTypes() != null) {
			data.setTypes(new LinkedHashSet<>(original.getTypes()));
		}
		data.setItems(original.getItems());
		data.setDescription("응답 값. 값이 없으면 null이다(키는 빠지지 않는다).");
		Map<String, Schema> properties = new LinkedHashMap<>(response.getProperties());
		properties.put("data", nullableIfDescribed(data));
		Schema nullable = new ObjectSchema();
		nullable.setDescription(response.getDescription() + " 이 API는 값이 없으면 data가 null이다.");
		nullable.setProperties(properties);
		nullable.setRequired(List.of("success", "code", "message", "data", "timestamp"));
		return nullable;
	}

	private static MediaType okJson(Operation operation) {
		ApiResponse ok = operation.getResponses() == null ? null : operation.getResponses().get("200");
		return ok == null || ok.getContent() == null ? null
				: ok.getContent().get(org.springframework.http.MediaType.APPLICATION_JSON_VALUE);
	}

	/**
	 * 인증 API(PUBLIC_AUTH)는 토큰을 읽지 않으므로 자물쇠를 없애고(security: []),
	 * 공개 조회(GET PUBLIC_GET)·공개 접수(POST PUBLIC_POST)는 토큰을 고를 수 있게 둔다(security: [{}, {accessToken: []}]).
	 * 나머지는 문서 전체의 기본값(토큰 필요)을 따른다.
	 */
	static void markAccess(String method, String path, Operation operation) {
		if (ApiPolicy.matches(ApiPolicy.PUBLIC_AUTH, path)) {
			operation.setSecurity(List.of());
			appendDescription(operation, NO_TOKEN_NOTE);
		} else if (("GET".equals(method) && ApiPolicy.matches(ApiPolicy.PUBLIC_GET, path))
				|| ("POST".equals(method) && ApiPolicy.matches(ApiPolicy.PUBLIC_POST, path))) {
			operation.setSecurity(List.of(new SecurityRequirement(), new SecurityRequirement().addList(ACCESS_TOKEN)));
			appendDescription(operation, OPTIONAL_TOKEN_NOTE);
		}
	}

	/**
	 * API마다 일어날 수 있는 실패 응답을 붙인다. 입력이 있으면 400, 토큰이 필요하면 401, 관리자 전용이면 403,
	 * 경로에 대상 ID가 있으면 404, IP별 요청 제한(ApiPolicy.RATE_LIMITS)을 받으면 429. 이미 적힌 응답은 그대로 둔다.
	 * 컨트롤러에 @ApiErrorCodes로 적은 코드는 그 상태코드의 응답에 코드별 예시로 더한다(#265). 이때 404는 짐작하지 않는다.
	 */
	static void addErrorResponses(String method, String path, Operation operation) {
		ApiResponses responses = operation.getResponses() == null ? new ApiResponses() : operation.getResponses();
		List<ErrorCode> declared = takeDeclaredErrorCodes(operation);
		boolean hasInput = operation.getRequestBody() != null
				|| (operation.getParameters() != null && !operation.getParameters().isEmpty());
		if (hasInput) {
			addError(responses, "400", "입력값이 올바르지 않음. errors에 항목별 사유가 있다(INVALID_INPUT 등).",
					ErrorCode.INVALID_INPUT, List.of(Map.of("field", "email", "reason", "이메일 형식이 올바르지 않습니다.")));
		}
		if (operation.getSecurity() == null) {
			addError(responses, "401", "로그인이 필요하거나 토큰이 만료·폐기됨(UNAUTHORIZED, TOKEN_EXPIRED)",
					ErrorCode.UNAUTHORIZED, null);
		}
		if (ApiPolicy.matches(ApiPolicy.ADMIN_API, path) && !ApiPolicy.matches(ApiPolicy.PUBLIC_AUTH, path)) {
			addError(responses, "403", "관리자 권한이 없음(FORBIDDEN)", ErrorCode.FORBIDDEN, null);
		}
		if (path.contains("{") && declared.isEmpty()) {
			addError(responses, "404", "대상을 찾을 수 없음. 코드는 대상마다 다르다(PRODUCT_NOT_FOUND 등).",
					ErrorCode.NOT_FOUND, null);
		}
		if (ApiPolicy.RATE_LIMITS.stream().anyMatch(rule -> rule.method().name().equals(method)
				&& ApiPolicy.matches(List.of(rule.pattern()), path))) {
			ApiResponse tooMany = error("요청이 너무 많음. Retry-After(초)만큼 기다렸다가 다시 보낸다(TOO_MANY_REQUESTS).",
					ErrorCode.TOO_MANY_REQUESTS, null);
			tooMany.addHeaderObject("Retry-After", new Header().description("다시 보낼 수 있을 때까지 남은 초")
					.schema(new IntegerSchema()));
			responses.putIfAbsent("429", tooMany);
		}
		addDeclaredErrors(responses, declared);
		operation.setResponses(declared.isEmpty() ? responses : sortedByStatus(responses));
	}

	/** 적은 코드로 늘어난 응답을 상태코드 순으로 둔다(Swagger UI는 적힌 순서대로 보여 준다). */
	private static ApiResponses sortedByStatus(ApiResponses responses) {
		ApiResponses sorted = new ApiResponses();
		responses.entrySet().stream()
				.sorted(Map.Entry.comparingByKey())
				.forEach(entry -> sorted.addApiResponse(entry.getKey(), entry.getValue()));
		return sorted;
	}

	/** @ApiErrorCodes로 적은 코드를 꺼내고, 문서에는 남기지 않는다. */
	@SuppressWarnings("unchecked")
	private static List<ErrorCode> takeDeclaredErrorCodes(Operation operation) {
		Map<String, Object> extensions = operation.getExtensions();
		Object codes = extensions == null ? null : extensions.remove(ERROR_CODES);
		if (extensions != null && extensions.isEmpty()) {
			operation.setExtensions(null);
		}
		return codes == null ? List.of() : (List<ErrorCode>) codes;
	}

	/**
	 * 적은 코드를 상태코드별로 모아 실패 응답에 코드별 예시로 둔다. 그 상태코드에 공통 응답(400 INVALID_INPUT 등)이 있으면
	 * 그 예시도 함께 남기고, 설명 끝에 이 API가 더 보내는 코드를 적는다.
	 */
	private static void addDeclaredErrors(ApiResponses responses, List<ErrorCode> declared) {
		Map<String, List<ErrorCode>> byStatus = new LinkedHashMap<>();
		declared.forEach(code -> byStatus.computeIfAbsent(String.valueOf(code.getStatus().value()),
				status -> new ArrayList<>()).add(code));
		byStatus.forEach((status, codes) -> {
			ApiResponse common = responses.get(status);
			Map<String, Example> examples = new LinkedHashMap<>();
			if (common != null) {
				MediaType media = common.getContent() == null ? null
						: common.getContent().get(org.springframework.http.MediaType.APPLICATION_JSON_VALUE);
				// 컨트롤러가 직접 적은 응답(예시가 하나가 아님)은 그대로 둔다.
				if (media == null || !(media.getExample() instanceof Map<?, ?> single)) {
					return;
				}
				examples.put(String.valueOf(single.get("code")), example(single));
			}
			List<String> added = new ArrayList<>();
			for (ErrorCode code : codes) {
				if (examples.putIfAbsent(code.name(), example(errorExample(code, null))) == null) {
					added.add(code.name());
				}
			}
			if (added.isEmpty()) {
				return;
			}
			ApiResponse response = common == null ? new ApiResponse().description("오류 코드: " + String.join(", ", added))
					: common.description(common.getDescription() + " 이 API는 " + String.join(", ", added) + "도 보낸다.");
			// 새 MediaType으로 바꿔 예시 하나(example)와 코드별 예시(examples)가 함께 적히지 않게 한다.
			responses.addApiResponse(status, response.content(new Content().addMediaType(
					org.springframework.http.MediaType.APPLICATION_JSON_VALUE, new MediaType()
							.schema(new Schema<>().$ref(SCHEMA_REF + ERROR_RESPONSE))
							.examples(examples))));
		});
	}

	/** 코드별 예시. 요약은 사용자에게 보여 줄 안내 문구다. */
	private static Example example(Map<?, ?> value) {
		return new Example().summary(String.valueOf(value.get("message"))).value(value);
	}

	private static void addError(ApiResponses responses, String status, String description, ErrorCode code,
			List<Map<String, String>> errors) {
		responses.putIfAbsent(status, error(description, code, errors));
	}

	private static ApiResponse error(String description, ErrorCode code, List<Map<String, String>> errors) {
		return new ApiResponse().description(description).content(new Content().addMediaType(
				org.springframework.http.MediaType.APPLICATION_JSON_VALUE, new MediaType()
						.schema(new Schema<>().$ref("#/components/schemas/" + ERROR_RESPONSE))
						.example(errorExample(code, errors))));
	}

	/** 실패 응답 예시. 실제 실패 응답처럼 data는 없고, errors는 입력값 오류일 때만 있다(#263). */
	private static Map<String, Object> errorExample(ErrorCode code, List<Map<String, String>> errors) {
		Map<String, Object> example = new LinkedHashMap<>();
		example.put("success", false);
		example.put("code", code.name());
		example.put("message", code.getMessage());
		if (errors != null) {
			example.put("errors", errors);
		}
		example.put("timestamp", "2026-11-14T12:00:00+09:00");
		return example;
	}

	/** 실패 응답(ApiResponse의 실패 모양) */
	private static Schema<?> errorResponseSchema() {
		return new ObjectSchema()
				.description("실패 응답. 화면은 code로 분기한다.")
				.addProperty("success", new BooleanSchema().description("실패라 항상 false").example(false))
				.addProperty("code", new StringSchema().description("오류 코드(문서 첫 화면의 오류 코드 표 참고)")
						.example("INVALID_INPUT"))
				.addProperty("message", new StringSchema().description("사용자에게 보여 줄 안내 문구"))
				.addProperty("errors", new ArraySchema()
						.description("입력값 검증 실패(400 INVALID_INPUT)일 때만 있는 항목별 사유")
						.items(new ObjectSchema()
								.addProperty("field", new StringSchema().description("요청 항목 이름"))
								.addProperty("reason", new StringSchema().description("사유"))))
				.addProperty("timestamp", new StringSchema().format("date-time").description("응답 시각"));
	}

	private static void appendDescription(Operation operation, String note) {
		String description = operation.getDescription();
		operation.setDescription(description == null || description.isBlank() ? note : description + "\n\n" + note);
	}

	private static Info info(String title, String description) {
		return new Info().title(title).version("v1").description(description);
	}

	@SafeVarargs
	private static String[] paths(List<String>... groups) {
		return Stream.of(groups).flatMap(List::stream).filter(Objects::nonNull).toArray(String[]::new);
	}
}
