package com.example.shopping.global.security;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.redis.RedisCircuitBreaker;
import com.example.shopping.global.redis.SharedCounter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 악용되기 쉬운 API를 IP별로 분당 횟수 제한한다.
 * - 로그인 없이 호출하거나 비밀번호를 검사하는 API: 비밀번호 대입, 가입·문의 도배, 해시 연산을 노린 부하 공격을 줄인다.
 * - 주문·결제·취소: 호출할 때마다 PG사 API나 재고 변경이 따라오므로 반복 호출로 PG 호출 한도를 소진시키지 못하게 한다.
 * 정상 동작 시 Redis 카운터를 공유하고, Redis 장애 시에는 각 인스턴스의 제한으로 요청을 완화한다(SharedCounter).
 */
public class RateLimitFilter extends OncePerRequestFilter {
<<<<<<< HEAD
	private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);
	private static final DefaultRedisScript<Long> INCREMENT_SCRIPT = new DefaultRedisScript<>("""
			local count = redis.call('INCR', KEYS[1])
			if count == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
			return count
			""", Long.class);

	// 보안 설정과 같은 방식으로 경로를 비교한다. *는 경로 한 칸(주문번호 등)을 뜻한다.
	private static final List<Rule> RULES = List.of(
			rule(HttpMethod.POST, "/api/v1/auth/login", "POST /api/v1/login"),
			rule(HttpMethod.POST, "/api/v1/auth/signup"),
			rule(HttpMethod.POST, "/api/v1/auth/refresh"),
			rule(HttpMethod.POST, "/api/v1/admin/auth/login", "POST /api/v1/login"),
			rule(HttpMethod.PATCH, "/api/v1/me/password"),
			rule(HttpMethod.POST, "/api/v1/quotes"),
			rule(HttpMethod.POST, "/api/v1/support/inquiries"),
			rule(HttpMethod.POST, "/api/v1/orders"),
			rule(HttpMethod.POST, "/api/v1/orders/*/cancel"),
			rule(HttpMethod.POST, "/api/v1/payments/confirm"),
			rule(HttpMethod.POST, "/api/v1/uploads"),
			rule(HttpMethod.POST, "/api/v1/uploads/presigned-url"),
			new Rule("GET /api/v1/products", PathPatternRequestMatcher.withDefaults()
					.matcher(HttpMethod.GET, "/api/v1/products/**"), true));
=======
	// 어떤 API를 어떻게 제한할지는 ApiPolicy.RATE_LIMITS에 둔다. 보안 설정과 같은 방식으로 경로를 비교한다.
	private static final List<Rule> RULES = ApiPolicy.RATE_LIMITS.stream()
			.map(limit -> new Rule(limit.bucket(),
					PathPatternRequestMatcher.withDefaults().matcher(limit.method(), limit.pattern()), limit.limit()))
			.toList();
>>>>>>> 73929110e222ea8029ec766b3929bf4f87955201

	private static final long WINDOW_MILLIS = 60_000;
	private static final int MAX_TRACKED_KEYS = 100_000;

	private final int requestsPerMinute;
	private final int publicProductRequestsPerMinute;
	private final HandlerExceptionResolver resolver;
	private final Clock clock;
	private final SharedCounter counter;
	private final KeyedHash clientKeyHashes;

	public RateLimitFilter(int requestsPerMinute, HandlerExceptionResolver resolver, Clock clock,
			StringRedisTemplate redisTemplate, KeyedHash clientKeyHashes) {
		this(requestsPerMinute, 120, resolver, clock, redisTemplate, clientKeyHashes);
	}

	public RateLimitFilter(int requestsPerMinute, int publicProductRequestsPerMinute,
			HandlerExceptionResolver resolver, Clock clock, StringRedisTemplate redisTemplate,
			KeyedHash clientKeyHashes) {
		this(requestsPerMinute, publicProductRequestsPerMinute, resolver, clock, redisTemplate,
				new RedisCircuitBreaker(clock), clientKeyHashes);
	}

	/** @param clientKeyHashes Redis 키에 넣을 클라이언트 IP를 해시한다(SecretHashes.RATE_LIMIT_KEY). */
	public RateLimitFilter(int requestsPerMinute, int publicProductRequestsPerMinute,
			HandlerExceptionResolver resolver, Clock clock, StringRedisTemplate redisTemplate,
			RedisCircuitBreaker redisCircuitBreaker, KeyedHash clientKeyHashes) {
		this.requestsPerMinute = requestsPerMinute;
		this.publicProductRequestsPerMinute = publicProductRequestsPerMinute;
		this.resolver = resolver;
		this.clock = clock;
		this.counter = new SharedCounter("rate-limit", redisTemplate, redisCircuitBreaker, clock, MAX_TRACKED_KEYS);
		this.clientKeyHashes = clientKeyHashes;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Rule rule = RULES.stream().filter(r -> r.matcher.matches(request)).findFirst().orElse(null);
		if (rule == null) {
			chain.doFilter(request, response);
			return;
		}

		long now = clock.millis();
		// 분 단위 구간마다 센다. 주문번호가 달라도 같은 API면 한 묶음이다.
		String key = "rate-limit:" + now / WINDOW_MILLIS + ":" + clientKey(request) + " " + rule.bucket;
		long count = counter.increment(key, Duration.ofMillis(WINDOW_MILLIS));
		int limit = switch (rule.limit) {
			case DEFAULT -> requestsPerMinute;
			case PUBLIC_READ -> publicProductRequestsPerMinute;
			// 자동 완성은 검색어 한 번에 여러 번 부르므로 공개 조회 한도의 두 배까지 받는다.
			case AUTOCOMPLETE -> publicProductRequestsPerMinute * 2;
		};
		if (count > limit) {
			long retryAfterSeconds = Math.max(1, (WINDOW_MILLIS - now % WINDOW_MILLIS + 999) / 1000);
			response.setHeader("Retry-After", Long.toString(retryAfterSeconds));
			resolver.resolveException(request, response, null, new BusinessException(ErrorCode.TOO_MANY_REQUESTS));
			return;
		}
		chain.doFilter(request, response);
	}

	/** Redis 키에 클라이언트 IP를 그대로 남기지 않는다(#136). 서버 키로 해시해 Redis를 볼 수 있어도 접속 IP를 알 수 없다. */
	String clientKey(HttpServletRequest request) {
		return clientKeyHashes.hash(request.getRemoteAddr());
	}

	private record Rule(String bucket, RequestMatcher matcher, ApiPolicy.Limit limit) {
	}
}
