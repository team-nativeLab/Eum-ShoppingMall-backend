package com.example.shopping.domain.support.service;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.redis.RedisCircuitBreaker;
import com.example.shopping.global.redis.SharedCounter;
import com.example.shopping.global.security.KeyedHash;
import com.example.shopping.global.security.SecretHashes;

/**
 * 비회원 1:1 문의의 도배와 비밀번호 대입을 막는다(#303). IP별 분당 제한(ApiPolicy)과 별개로 IP를 바꿔 가며 보내는 요청을 센다.
 * <ul>
 * <li>접수: 같은 전화번호나 이메일로 첫 접수부터 24시간 동안 한도까지만 받는다. 취소해도 접수한 수는 줄지 않는다.</li>
 * <li>조회·취소: 한 문의번호에 비밀번호를 첫 실패부터 1시간 동안 한도만큼 틀리면, 그 시간이 끝날 때까지 맞는 비밀번호도 받지 않는다.
 * 없는 문의번호도 똑같이 세어 문의가 있는지 드러내지 않는다.</li>
 * </ul>
 * 횟수는 Redis로 서버끼리 공유하고, Redis 장애 중에는 서버별로 센다(SharedCounter).
 */
@Component
public class GuestInquiryGuard {

	static final Duration SUBMISSION_WINDOW = Duration.ofDays(1);
	static final Duration FAILURE_WINDOW = Duration.ofHours(1);
	private static final String SUBMISSION_KEY_PREFIX = "support:guest-inquiry-submissions:";
	private static final String FAILURE_KEY_PREFIX = "support:guest-inquiry-failures:";
	private static final int MAX_LOCAL_KEYS = 10_000;

	private final SharedCounter submissions;
	private final SharedCounter failures;
	private final KeyedHash keyHashes;
	private final int dailyLimit;
	private final int maxPasswordFailures;

	public GuestInquiryGuard(StringRedisTemplate redis, RedisCircuitBreaker redisCircuitBreaker,
			SecretHashes secretHashes, @Value("${security.guest-inquiry.daily-limit:5}") int dailyLimit,
			@Value("${security.guest-inquiry.max-password-failures:10}") int maxPasswordFailures) {
		Clock clock = Clock.systemUTC();
		this.submissions = new SharedCounter("guest-inquiry-submission", redis, redisCircuitBreaker, clock,
				MAX_LOCAL_KEYS);
		this.failures = new SharedCounter("guest-inquiry-failure", redis, redisCircuitBreaker, clock, MAX_LOCAL_KEYS);
		this.keyHashes = secretHashes.forPurpose(SecretHashes.GUEST_INQUIRY_KEY);
		this.dailyLimit = dailyLimit;
		this.maxPasswordFailures = maxPasswordFailures;
	}

	/** 새로 접수하기 직전에 부른다. 적은 연락처 가운데 하나라도 하루 한도를 넘으면 429(INQUIRY_DAILY_LIMIT_EXCEEDED) */
	public void countSubmission(String phone, String email) {
		countContact("phone", phone);
		countContact("email", email == null ? null : email.toLowerCase(Locale.ROOT));
	}

	private void countContact(String type, String contact) {
		// 동시에 들어온 요청도 한도를 넘지 못하게 확인과 증가를 나누지 않고 올린 값으로 판단한다.
		if (contact != null && submissions.increment(SUBMISSION_KEY_PREFIX + keyHashes.hash(type, contact),
				SUBMISSION_WINDOW) > dailyLimit) {
			throw new BusinessException(ErrorCode.INQUIRY_DAILY_LIMIT_EXCEEDED);
		}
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
