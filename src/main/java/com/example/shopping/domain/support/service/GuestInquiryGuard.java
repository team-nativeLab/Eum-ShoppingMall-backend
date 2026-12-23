package com.example.shopping.domain.support.service;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.redis.RedisCircuitBreaker;
import com.example.shopping.global.redis.SharedCounter;

/**
 * 비회원 1:1 문의의 비밀번호 대입을 막는다(#303). IP별 분당 제한(ApiPolicy)과 별개로 IP를 바꿔 가며 보내는 요청을 센다.
 * <ul>
 * <li>조회·취소: 한 문의번호에 비밀번호를 첫 실패부터 1시간 동안 한도만큼 틀리면, 그 시간이 끝날 때까지 맞는 비밀번호도 받지 않는다.
 * 없는 문의번호도 똑같이 세어 문의가 있는지 드러내지 않는다.</li>
 * </ul>
 * 횟수는 Redis로 서버끼리 공유하고, Redis 장애 중에는 서버별로 센다(SharedCounter).
 */
@Component
public class GuestInquiryGuard {

	static final Duration FAILURE_WINDOW = Duration.ofHours(1);
	private static final String FAILURE_KEY_PREFIX = "support:guest-inquiry-failures:";
	private static final int MAX_LOCAL_KEYS = 10_000;

	private final SharedCounter failures;
	private final int maxPasswordFailures;

	public GuestInquiryGuard(StringRedisTemplate redis, RedisCircuitBreaker redisCircuitBreaker,
			@Value("${security.guest-inquiry.max-password-failures:10}") int maxPasswordFailures) {
		Clock clock = Clock.systemUTC();
		this.failures = new SharedCounter("guest-inquiry-failure", redis, redisCircuitBreaker, clock, MAX_LOCAL_KEYS);
		this.maxPasswordFailures = maxPasswordFailures;
	}

	/** 비밀번호를 비교하기 전에 부른다. 여러 번 틀려 막힌 문의번호면 429(INQUIRY_PASSWORD_LOCKED) */
	public void checkPasswordAllowed(Long inquiryId) {
		if (failures.get(FAILURE_KEY_PREFIX + inquiryId) >= maxPasswordFailures) {
			throw new BusinessException(ErrorCode.INQUIRY_PASSWORD_LOCKED);
		}
	}

	public void recordPasswordFailure(Long inquiryId) {
		failures.increment(FAILURE_KEY_PREFIX + inquiryId, FAILURE_WINDOW);
	}

	public void resetPasswordFailures(Long inquiryId) {
		failures.reset(FAILURE_KEY_PREFIX + inquiryId);
	}
}
