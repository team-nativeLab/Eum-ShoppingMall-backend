package com.example.shopping.domain.benefit.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import com.example.shopping.domain.benefit.dto.request.AdminPointRequest;
import com.example.shopping.domain.benefit.dto.response.AdminPointResponse;
import com.example.shopping.domain.benefit.entity.AdminPointIdempotencyRecord;
import com.example.shopping.domain.benefit.repository.AdminPointIdempotencyRepository;
import com.example.shopping.domain.benefit.repository.PointHistoryRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

/** 관리자 적립금 지급·차감의 DB 원장과 HTTP 재시도 기록을 하나의 트랜잭션으로 묶는다. */
@Service
public class AdminPointIdempotencyService {

	public static final Duration RETENTION = Duration.ofDays(7);
	private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._:-]{1,128}");

	private final AdminPointIdempotencyRepository idempotencyRepository;
	private final PointHistoryRepository pointHistoryRepository;
	private final PointService pointService;
	private final TransactionTemplate transactionTemplate;

	public AdminPointIdempotencyService(AdminPointIdempotencyRepository idempotencyRepository,
			PointHistoryRepository pointHistoryRepository, PointService pointService,
			PlatformTransactionManager transactionManager) {
		this.idempotencyRepository = idempotencyRepository;
		this.pointHistoryRepository = pointHistoryRepository;
		this.pointService = pointService;
		this.transactionTemplate = new TransactionTemplate(transactionManager);
	}

	public Result adjust(Long adminId, String key, AdminPointRequest request) {
		if (!StringUtils.hasText(key)) {
			throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REQUIRED);
		}
		if (!KEY.matcher(key).matches()) {
			throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_INVALID);
		}
		String requestHash = fingerprint(request);

		Optional<Result> existing = existing(adminId, key, requestHash);
		if (existing.isPresent()) {
			return existing.get();
		}

		try {
			return transactionTemplate.execute(status -> {
				// 기존 키 행 잠금이 같은 키의 병렬 요청과 보존 기간 만료를 직렬화한다.
				var stored = idempotencyRepository.findForUpdate(adminId, key);
				if (stored.isPresent()) {
					AdminPointIdempotencyRecord record = stored.get();
					if (record.getCreatedAt().isBefore(LocalDateTime.now().minus(RETENTION))) {
						idempotencyRepository.delete(record);
						idempotencyRepository.flush();
					} else {
						return replayOrConflict(record, requestHash);
					}
				}
				AdminPointResponse response = pointService.adjust(adminId, request);
				// unique(admin_id, idempotency_key)는 동시 경합의 최종 조정자다. 이 삽입이 실패하면
				// 아래 원장·잔액 변경도 같은 트랜잭션에서 전부 롤백한다.
				idempotencyRepository.saveAndFlush(AdminPointIdempotencyRecord.create(adminId, key, requestHash,
						response.id(), LocalDateTime.now()));
				return new Result(response, false);
			});
		} catch (DataIntegrityViolationException e) {
			// unique key 경합에서 진 요청은 완전히 롤백된 뒤 승자의 저장 결과를 읽는다.
			Optional<Result> winner = existing(adminId, key, requestHash);
			if (winner.isPresent()) {
				return winner.get();
			}
			throw e;
		}
	}

	/**
	 * 같은 관리자가 이 키로 처리한 지급·차감 결과. 재전송 응답과 같은 원장 행을 돌려준다.
	 * 처리한 적이 없거나 보존 기간(7일)이 지났으면 404, 키 형식이 틀리면 400
	 */
	public Stored find(Long adminId, String key) {
		if (!StringUtils.hasText(key) || !KEY.matcher(key).matches()) {
			throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_INVALID);
		}
		AdminPointIdempotencyRecord record = idempotencyRepository.findByAdminIdAndIdempotencyKey(adminId, key)
				.filter(r -> !r.getCreatedAt().isBefore(LocalDateTime.now().minus(RETENTION)))
				.orElseThrow(() -> new BusinessException(ErrorCode.IDEMPOTENCY_KEY_NOT_FOUND));
		var history = pointHistoryRepository.findById(record.getPointHistoryId())
				.orElseThrow(() -> new IllegalStateException("Idempotent point ledger row is missing"));
		return new Stored(record.getIdempotencyKey(), AdminPointResponse.from(history), record.getCreatedAt(),
				record.getCreatedAt().plus(RETENTION));
	}

	private Optional<Result> existing(Long adminId, String key, String requestHash) {
		return idempotencyRepository.findByAdminIdAndIdempotencyKey(adminId, key)
				.filter(record -> !record.getCreatedAt().isBefore(LocalDateTime.now().minus(RETENTION)))
				.map(record -> replayOrConflict(record, requestHash));
	}

	private Result replayOrConflict(AdminPointIdempotencyRecord record, String requestHash) {
		if (!MessageDigest.isEqual(record.getRequestHash().getBytes(StandardCharsets.US_ASCII),
				requestHash.getBytes(StandardCharsets.US_ASCII))) {
			throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_CONFLICT);
		}
		var history = pointHistoryRepository.findById(record.getPointHistoryId())
				.orElseThrow(() -> new IllegalStateException("Idempotent point ledger row is missing"));
		return new Result(AdminPointResponse.from(history), true);
	}

	private static String fingerprint(AdminPointRequest request) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			update(digest, request.memberId());
			update(digest, request.amount());
			update(digest, request.reason());
			update(digest, request.description());
			update(digest, request.expiresAt());
			return HexFormat.of().formatHex(digest.digest());
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is not available", e);
		}
	}

	/** Length prefixes distinguish null, empty text, and field-boundary combinations. */
	private static void update(MessageDigest digest, Object value) {
		String text = value == null ? "" : value.toString();
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		byte[] length = (value == null ? "-1:" : bytes.length + ":").getBytes(StandardCharsets.US_ASCII);
		digest.update(length);
		digest.update(bytes);
	}

	public record Result(AdminPointResponse response, boolean replayed) {
	}

	/** 저장한 처리 결과 */
	public record Stored(String idempotencyKey, AdminPointResponse response, LocalDateTime processedAt,
			LocalDateTime expiresAt) {
	}
}
