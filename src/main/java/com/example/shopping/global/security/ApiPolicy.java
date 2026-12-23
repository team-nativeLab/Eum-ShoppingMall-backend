package com.example.shopping.global.security;

import java.util.List;
import java.util.Set;

import org.springframework.http.HttpMethod;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * API별 공개 여부·요청 제한·감사 대상을 한 곳에 둔다. 보안 설정(SecurityConfig), IP별 요청 제한(RateLimitFilter),
 * 관리자 감사 기록(AdminAuditInterceptor)이 모두 이 표를 읽는다. API를 추가하거나 경로를 바꾸면 여기만 고치고,
 * ApiPolicyTests가 실제 엔드포인트와 맞는지(관리자 기능이 관리자 전용·감사 대상인지, 지운 경로가 남지 않았는지) 확인한다.
 * 경로는 Spring 경로 패턴으로 적는다(* = 경로 한 칸, ** = 여러 칸). 표에 없는 API는 로그인한 회원만 부를 수 있다.
 */
public final class ApiPolicy {

	public static final String ADMIN_REFRESH = "/api/v1/admin/auth/refresh";
	public static final String ADMIN_LOGOUT = "/api/v1/admin/auth/logout";
	public static final String ADMIN_MFA_SETUP = "/api/v1/admin/auth/mfa/setup";
	public static final String ADMIN_MFA_VERIFY = "/api/v1/admin/auth/mfa/verify";

	/**
	 * 관리자 OTP(보류 중, #164·#252)·재발급·로그아웃. 관리자도 웹 로그인(/api/v1/auth/login)으로 들어오고(#252), 관리자 세션은
	 * 회원 세션과 쿠키·경로를 나눠 고객 사이트에서 쓸 수 없게 한다(#163). /admin 아래에 있지만 로그인 없이 부른다.
	 * 로그인 단계별 성공·실패는 AuthService가 감사 로그에 따로 남긴다.
	 */
	public static final List<String> ADMIN_AUTH = List.of(ADMIN_MFA_SETUP, ADMIN_MFA_VERIFY, ADMIN_REFRESH,
			ADMIN_LOGOUT);

	public static final String APP_LOGIN = "/api/v1/app/auth/login";
	public static final String APP_REFRESH = "/api/v1/app/auth/refresh";
	public static final String APP_LOGOUT = "/api/v1/app/auth/logout";
	public static final String APP_SOCIAL_LOGIN = "/api/v1/app/auth/social/*/login";
	public static final String APP_SOCIAL_SIGNUP = "/api/v1/app/auth/social/signup";

	/** 웹 카카오·구글 로그인과 그 가입(#225). 로그인하면 Refresh 토큰을 쿠키로 준다. */
	public static final String SOCIAL_LOGIN = "/api/v1/auth/social/*/login";
	public static final String SOCIAL_SIGNUP = "/api/v1/auth/social/signup";

	/**
	 * 앱 인증(#203). 웹(쿠키)과 달리 Refresh 토큰을 응답·요청 본문으로 주고받는다.
	 * 브라우저 요청(Origin 헤더가 있는 요청)은 RefreshCookieOriginFilter가 모두 거절한다.
	 */
	public static final List<String> APP_AUTH = List.of(APP_LOGIN, APP_REFRESH, APP_LOGOUT, APP_SOCIAL_LOGIN,
			APP_SOCIAL_SIGNUP);

	/**
	 * 로그인 없이 부르는 인증 API. 이 경로에서는 Access 토큰을 읽지 않아, 프론트가 만료된 토큰을 붙인 채
	 * 로그인·재발급해도 토큰 오류(401)로 막히지 않는다.
	 * 로그아웃도 여기에 둔다. 로그아웃은 쿠키의 Refresh 토큰만 폐기하므로 Access 토큰이 필요 없고,
	 * Access 토큰이 만료된 뒤(15분) 누른 로그아웃이 401로 막히면 Refresh 토큰이 남아 그 브라우저로 로그인 상태를 되살릴 수 있다.
	 */
	public static final List<String> PUBLIC_AUTH = List.of(
			"/api/v1/auth/signup",
			"/api/v1/auth/login",
			"/api/v1/auth/refresh",
			"/api/v1/auth/logout",
			"/api/v1/auth/email-verifications",
			"/api/v1/auth/email-verifications/confirm",
			"/api/v1/auth/password-reset",
			"/api/v1/auth/password-reset/confirm",
			"/api/v1/auth/find-email",
			SOCIAL_LOGIN,
			SOCIAL_SIGNUP,
			APP_LOGIN,
			APP_REFRESH,
			APP_LOGOUT,
			APP_SOCIAL_LOGIN,
			APP_SOCIAL_SIGNUP,
			ADMIN_MFA_SETUP,
			ADMIN_MFA_VERIFY,
			ADMIN_REFRESH,
			ADMIN_LOGOUT);

	/**
	 * 로그인 없이 조회하는 공개 데이터(GET): 메인, 사업자 정보, 추천 검색어, 카테고리, 상품(연관·추천 포함), 브랜드, 이벤트, 공지,
	 * FAQ, 고정 콘텐츠, 약관 문서, 앱 설정, 배송비 정책, 주문서 선택지, 할인 안내, 환불 계좌 은행 목록, 업로드된 이미지
	 */
	public static final List<String> PUBLIC_GET = List.of(
			"/files/**",
			"/api/v1/home",
			"/api/v1/popups",
			"/api/v1/company",
			"/api/v1/search/recommended-keywords",
			"/api/v1/app/config",
			"/api/v1/shipping-policy",
			"/api/v1/shipping-policy/remote-area",
			"/api/v1/checkout/options",
			"/api/v1/discount-policy",
			"/api/v1/refund-banks",
			"/api/v1/contents/**",
			"/api/v1/legal-documents/**",
			"/api/v1/categories/**",
			"/api/v1/products/**",
			"/api/v1/brands",
			"/api/v1/brands/**",
			"/api/v1/events",
			"/api/v1/events/**",
			"/api/v1/notices/**",
			"/api/v1/faqs/**");

	/**
	 * 로그인 없이 보내는 요청(POST). 견적 문의·1:1 문의는 비회원도 접수하고, 같은 경로의 GET(내 내역)은 로그인이 필요하다.
	 * 비회원 문의 조회·취소(#303)는 문의번호와 비밀번호로 확인한다.
	 * PG 웹훅은 저장한 비밀값과 PG 재조회로 확인한다.
	 */
	public static final List<String> PUBLIC_POST = List.of(
			"/api/v1/quotes",
			"/api/v1/support/inquiries",
			"/api/v1/support/guest-inquiries/lookup",
			"/api/v1/support/guest-inquiries/cancel",
			"/api/v1/payments/webhook");

	/** 관리자 API. 이미지 업로드는 /admin 밖에 있지만 관리자만 쓴다. */
	public static final List<String> ADMIN_API = List.of(
			"/api/v1/admin/**",
			"/api/v1/uploads",
			"/api/v1/uploads/**");

	/**
	 * 관리자 API의 변경 요청 중 감사 로그에 남기지 않는 것. 관리자 로그인·OTP는 AuthService가 성공·실패를 따로 남기고,
	 * 재발급·로그아웃은 로그인 상태만 바꾼다. 직접 업로드 주소 발급은 아무것도 바꾸지 않는다(업로드 완료 요청을 남긴다).
	 */
	public static final List<String> AUDIT_EXCLUDED = List.of(
			ADMIN_MFA_SETUP,
			ADMIN_MFA_VERIFY,
			ADMIN_REFRESH,
			ADMIN_LOGOUT,
			"/api/v1/uploads/presigned-url");

	/**
	 * 개인정보가 보이는 관리자 조회 API. 누가 언제 누구의 정보를 봤는지 감사 로그에 남긴다(#138).
	 * 개인정보의 안전성 확보조치 기준 제8조(접속기록 보관)는 조회도 남기도록 한다. 대시보드 집계처럼 개인정보가 없는 조회는 넣지 않는다.
	 */
	public static final List<String> AUDITED_READS = List.of(
			"/api/v1/admin/users",
			"/api/v1/admin/users/{userId}",
			"/api/v1/admin/orders",
			"/api/v1/admin/orders/{orderId}",
			"/api/v1/admin/inquiries",
			"/api/v1/admin/inquiries/{inquiryId}",
			"/api/v1/admin/product-questions",
			"/api/v1/admin/product-questions/{questionId}",
			"/api/v1/admin/reviews",
			// 리뷰 신고(1-2)는 신고한 회원의 이름을 보여 준다.
			"/api/v1/admin/review-reports",
			"/api/v1/admin/suppliers",
			"/api/v1/admin/quotes",
			"/api/v1/admin/points",
			"/api/v1/admin/points/idempotency-keys/{idempotencyKey}",
			// 취소·반품·교환 신청(#258)은 회수지(이름·연락처·주소)를 보여 준다.
			"/api/v1/admin/claims",
			"/api/v1/admin/claims/{claimId}",
			"/api/v1/admin/audit-logs");

	/** 로그인 없이 여는 운영 경로. API 문서는 켰을 때만 있다(API_DOCS_ENABLED). */
	public static final List<String> PUBLIC_OPERATIONS = List.of(
			"/error",
			"/actuator/health/**",
			"/swagger-ui/**",
			"/swagger-ui.html",
			"/v3/api-docs/**");

	/** 헬스 체크 외의 운영 엔드포인트는 켜더라도 관리자만 본다. */
	public static final List<String> ADMIN_OPERATIONS = List.of("/actuator/**");

	/** 요청 제한 한도. DEFAULT는 security.rate-limit.requests-per-minute, 나머지는 public-product-requests-per-minute(자동 완성은 그 두 배) */
	public enum Limit {
		DEFAULT, PUBLIC_READ, AUTOCOMPLETE
	}

	/** @param bucket 같은 bucket끼리 함께 센다. 주문번호처럼 경로 값이 달라도 같은 API면 한 묶음이다. */
	public record RateLimit(HttpMethod method, String pattern, String bucket, Limit limit) {
	}

	/**
	 * IP별 분당 요청 제한. 위에서부터 처음 맞는 규칙 하나만 적용한다.
	 * - 로그인 없이 호출하거나 비밀번호를 검사하는 API: 비밀번호 대입, 가입·문의 도배, 해시 연산을 노린 부하 공격 대비
	 * - 주문·결제·취소: 호출마다 PG사 API나 재고 변경이 따라오므로 반복 호출로 PG 호출 한도를 소진시키지 못하게 한다.
	 */
	public static final List<RateLimit> RATE_LIMITS = List.of(
			// 웹(회원·관리자, #252)·앱 로그인은 한 묶음으로 세어 경로를 바꿔 한도를 피하지 못하게 한다.
			new RateLimit(HttpMethod.POST, "/api/v1/auth/login", "POST /api/v1/login", Limit.DEFAULT),
			new RateLimit(HttpMethod.POST, APP_LOGIN, "POST /api/v1/login", Limit.DEFAULT),
			// 카카오·구글 로그인(#225)도 같은 묶음으로 센다. 가입은 이메일 가입과 같은 묶음이다.
			new RateLimit(HttpMethod.POST, SOCIAL_LOGIN, "POST /api/v1/login", Limit.DEFAULT),
			new RateLimit(HttpMethod.POST, APP_SOCIAL_LOGIN, "POST /api/v1/login", Limit.DEFAULT),
			new RateLimit(HttpMethod.POST, SOCIAL_SIGNUP, "POST /api/v1/auth/signup", Limit.DEFAULT),
			new RateLimit(HttpMethod.POST, APP_SOCIAL_SIGNUP, "POST /api/v1/auth/signup", Limit.DEFAULT),
			// 로그인한 회원의 카카오·구글 연결(#260)도 호출마다 카카오·구글에 확인한다.
			post("/api/v1/me/social-accounts/*"),
			// OTP 코드 대입도 로그인과 같은 묶음으로 센다.
			new RateLimit(HttpMethod.POST, ADMIN_MFA_VERIFY, "POST /api/v1/login", Limit.DEFAULT),
			post(ADMIN_MFA_SETUP),
			post("/api/v1/auth/signup"),
			// 회원(웹·앱)·관리자 재발급도 한 묶음으로 센다.
			post("/api/v1/auth/refresh"),
			new RateLimit(HttpMethod.POST, APP_REFRESH, "POST /api/v1/auth/refresh", Limit.DEFAULT),
			new RateLimit(HttpMethod.POST, ADMIN_REFRESH, "POST /api/v1/auth/refresh", Limit.DEFAULT),
			// 인증번호 발송(메일 비용·스팸)과 확인(번호 대입)
			post("/api/v1/auth/email-verifications"),
			post("/api/v1/auth/email-verifications/confirm"),
			post("/api/v1/auth/password-reset"),
			post("/api/v1/auth/password-reset/confirm"),
			// 이메일 찾기(#234)는 알림톡을 보내므로 비용·도배를 막는다. 같은 번호에는 하루 3통까지만 보낸다(FindEmailService).
			post("/api/v1/auth/find-email"),
			// 현재 비밀번호를 확인하는 회원 API(비밀번호 변경, 탈퇴)는 한 묶음으로 센다(#162).
			// 탈퇴 API로 바꿔 가며 비밀번호를 넣어 보거나 BCrypt 연산을 늘리지 못하게 한다.
			new RateLimit(HttpMethod.PATCH, "/api/v1/me/password", "PASSWORD /api/v1/me", Limit.DEFAULT),
			new RateLimit(HttpMethod.DELETE, "/api/v1/me", "PASSWORD /api/v1/me", Limit.DEFAULT),
			post("/api/v1/quotes"),
			post("/api/v1/support/inquiries"),
			// 비회원 문의 조회·취소(#303)는 비밀번호를 확인하므로 한 묶음으로 센다.
			new RateLimit(HttpMethod.POST, "/api/v1/support/guest-inquiries/*", "POST /api/v1/support/guest-inquiries",
					Limit.DEFAULT),
			// 회원만 쓰지만 공개 게시판이라 도배를 막는다.
			post("/api/v1/products/*/questions"),
			// 리뷰 신고(1-2)도 신고 도배를 막는다.
			post("/api/v1/products/*/reviews/*/reports"),
			// 고객 이미지 업로드(1-3)는 저장 공간을 쓰므로 도배를 막는다. 관리자 업로드와 같은 한도다.
			post("/api/v1/me/uploads"),
			post("/api/v1/orders"),
			post("/api/v1/orders/*/cancel"),
			// 취소·반품·교환 신청(#258)은 환불 계좌를 확인할 때 계좌인증 비용이 든다.
			post("/api/v1/orders/*/claims"),
			// 쿠폰 코드 등록(#256)은 코드를 바꿔 가며 넣어 보지 못하게 막는다.
			post("/api/v1/me/coupons/redeem"),
			// 환불 계좌 확인(#241)은 호출마다 계좌인증 비용이 든다.
			post("/api/v1/orders/*/refund-account/verify"),
			post("/api/v1/payments/confirm"),
			post("/api/v1/uploads/presigned-url"),
			post("/api/v1/uploads"),
			// 공개 상품 조회는 화면 기능별로 따로 센다. 검색 한 번에 목록·필터 개수를 함께 부르고,
			// 자동 완성은 글자를 칠 때마다 부르므로 한 묶음으로 세면 한 사무실(같은 공인 IP) 직원 몇 명만으로도 막힌다.
			// 더 구체적인 경로를 먼저 둔다.
			new RateLimit(HttpMethod.GET, "/api/v1/products/suggestions", "GET /api/v1/products/suggestions",
					Limit.AUTOCOMPLETE),
			new RateLimit(HttpMethod.GET, "/api/v1/products/facets", "GET /api/v1/products/facets", Limit.PUBLIC_READ),
			new RateLimit(HttpMethod.GET, "/api/v1/products", "GET /api/v1/products", Limit.PUBLIC_READ),
			new RateLimit(HttpMethod.GET, "/api/v1/products/**", "GET /api/v1/products/{productId}", Limit.PUBLIC_READ));

	private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");
	private static final List<PathPattern> AUDITED_PATTERNS = parse(ADMIN_API);
	private static final List<PathPattern> AUDIT_EXCLUDED_PATTERNS = parse(AUDIT_EXCLUDED);
	private static final List<PathPattern> AUDITED_READ_PATTERNS = parse(AUDITED_READS);

	private ApiPolicy() {
	}

	/** 감사 대상: 관리자 API의 변경 요청(POST·PUT·PATCH·DELETE) 중 AUDIT_EXCLUDED에 없는 것 */
	public static boolean isAudited(String method, String path) {
		PathContainer container = PathContainer.parsePath(path);
		return WRITE_METHODS.contains(method) && matches(AUDITED_PATTERNS, container)
				&& !matches(AUDIT_EXCLUDED_PATTERNS, container);
	}

	/** 감사 대상 조회: AUDITED_READS의 GET 요청 */
	public static boolean isAuditedRead(String method, String path) {
		return "GET".equals(method) && matches(AUDITED_READ_PATTERNS, PathContainer.parsePath(path));
	}

	/** path가 patterns 중 하나와 맞는지 */
	public static boolean matches(List<String> patterns, String path) {
		return matches(parse(patterns), PathContainer.parsePath(path));
	}

	private static boolean matches(List<PathPattern> patterns, PathContainer path) {
		return patterns.stream().anyMatch(pattern -> pattern.matches(path));
	}

	private static List<PathPattern> parse(List<String> patterns) {
		return patterns.stream().map(PathPatternParser.defaultInstance::parse).toList();
	}

	private static RateLimit post(String pattern) {
		return new RateLimit(HttpMethod.POST, pattern, "POST " + pattern, Limit.DEFAULT);
	}
}
