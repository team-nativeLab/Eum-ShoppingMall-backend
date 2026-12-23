package com.example.shopping.domain.support.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import com.example.shopping.domain.consent.service.ConsentService;
import com.example.shopping.domain.consent.service.ConsentService.PrivacyConsent;
import com.example.shopping.domain.history.entity.StatusHistoryTarget;
import com.example.shopping.domain.history.service.StatusHistoryService;
import com.example.shopping.domain.support.dto.response.FaqResponse;
import com.example.shopping.domain.support.dto.request.InquiryCreateRequest;
import com.example.shopping.domain.support.dto.response.InquiryResponse;
import com.example.shopping.domain.support.dto.response.NoticeResponse;
import com.example.shopping.domain.support.entity.Inquiry;
import com.example.shopping.domain.support.entity.InquiryStatus;
import com.example.shopping.domain.support.repository.FaqRepository;
import com.example.shopping.domain.support.repository.InquiryRepository;
import com.example.shopping.domain.support.repository.NoticeRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.validation.SortValidator;
import com.example.shopping.global.validation.ContactFormats;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SupportService {

	private final NoticeRepository noticeRepository;
	private final FaqRepository faqRepository;
	private final InquiryRepository inquiryRepository;
	private final ConsentService consentService;
	private final StatusHistoryService statusHistoryService;
	private final TransactionTemplate transactionTemplate;
	private final PasswordEncoder passwordEncoder;
	private final GuestInquiryGuard guestInquiryGuard;

	static final Duration IDEMPOTENCY_RETENTION = Duration.ofDays(7);
	static final Duration DUPLICATE_WINDOW = Duration.ofMinutes(1);
	private static final int DUPLICATE_CANDIDATES = 20;
	/** 관리자 적립금 API와 같은 키 형식(1~128자 영문·숫자·._:-) */
	private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9._:-]{1,128}");

	public PageResponse<NoticeResponse> getNotices(Pageable pageable) {
		// 공지는 항상 고정 공지 먼저, 최신순으로 내려주므로 다른 정렬 기준은 받지 않는다. 예약 시각 전의 공지는 뺀다(#231).
		SortValidator.requireAllowed(pageable, Set.of());
		return PageResponse.from(
				noticeRepository.findPublished(LocalDateTime.now(), pageable).map(NoticeResponse::summary));
	}

	public NoticeResponse getNotice(Long noticeId) {
		return noticeRepository.findPublishedById(noticeId, LocalDateTime.now())
				.map(NoticeResponse::detail)
				.orElseThrow(() -> new BusinessException(ErrorCode.NOTICE_NOT_FOUND));
	}

	public List<FaqResponse> getFaqs() {
		return faqRepository.findByVisibleTrueOrderBySortOrderAscIdAsc().stream()
				.map(FaqResponse::from)
				.toList();
	}

	/**
	 * 1:1 문의 접수. 같은 접수를 다시 보내면 새로 만들지 않고 처음 접수 건을 돌려준다(#299).
	 * <ul>
	 * <li>Idempotency-Key를 보내면 같은 키·같은 내용을 7일 안에 다시 보낼 때 처음 건을 돌려준다. 같은 키에 다른 내용이면 409다.
	 * 동시에 들어와도 unique 키가 한 건만 남긴다.</li>
	 * <li>키가 없으면 같은 사람(회원은 회원 ID, 비회원은 같은 전화번호나 이메일)이 같은 유형·제목·내용·연락처를 1분 안에 다시 보낼 때
	 * 처음 건을 돌려준다(동시 요청까지 막지는 않는다).</li>
	 * <li>비회원이 정한 비밀번호가 다르면 다른 내용으로 본다. 새로 정한 비밀번호로 조회할 수 있어야 하기 때문이다(#303).</li>
	 * </ul>
	 * 비회원은 같은 연락처로 하루에 접수할 수 있는 수가 정해져 있다(GuestInquiryGuard). 다시 보낸 접수는 세지 않는다.
	 * 저장 트랜잭션이 unique 키 경합으로 롤백된 뒤 이긴 쪽을 읽으려고 이 메서드는 트랜잭션을 열지 않는다(테스트처럼 이미 있으면 따른다).
	 *
	 * @param memberId 로그인한 회원의 ID. 비회원이면 null
	 */
	@Transactional(propagation = Propagation.SUPPORTS)
	public InquiryCreation createInquiry(Long memberId, InquiryCreateRequest request, String idempotencyKey) {
		if (idempotencyKey != null && !IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
			throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_INVALID);
		}
		String phone = StringUtils.hasText(request.contactPhone()) ? ContactFormats.phone(request.contactPhone()) : null;
		String email = StringUtils.hasText(request.contactEmail()) ? request.contactEmail().trim() : null;
		if (memberId == null && phone == null && email == null) {
			// 비회원은 로그인해서 답변을 확인할 수 없으므로 연락처가 없으면 답변을 전달할 방법이 없다.
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		PrivacyConsent consent = consentService.privacyConsentForSubmission(memberId, request.privacyAgreed());
		Inquiry submission = Inquiry.create(memberId, request.inquiryType().trim(), request.title().trim(),
				request.content(), phone, email);
		// 회원은 로그인해서 조회·취소하므로 비밀번호를 두지 않는다.
		String guestPassword = memberId == null ? request.guestPassword() : null;

		Optional<Inquiry> earlier = idempotencyKey != null ? sameKey(idempotencyKey, submission, guestPassword)
				: recentDuplicate(submission, guestPassword);
		if (earlier.isPresent()) {
			return new InquiryCreation(InquiryResponse.from(earlier.get()), true);
		}
		if (memberId == null) {
			guestInquiryGuard.countSubmission(phone, email);
		}
		if (guestPassword != null) {
			submission.protectWithGuestPassword(passwordEncoder.encode(guestPassword));
		}
		if (consent != null) {
			submission.recordPrivacyConsent(consent.agreedAt(), consent.policyVersion());
		}
		submission.useIdempotencyKey(idempotencyKey);
		try {
			return transactionTemplate.execute(status -> {
				Inquiry saved = inquiryRepository.saveAndFlush(submission);
				statusHistoryService.record(StatusHistoryTarget.INQUIRY, saved.getId(), saved.getStatus(), "문의 접수");
				return new InquiryCreation(InquiryResponse.from(saved), false);
			});
		} catch (DataIntegrityViolationException e) {
			// 같은 키로 동시에 들어온 요청에 졌다. 이긴 쪽의 접수 건을 돌려준다.
			Optional<Inquiry> winner = idempotencyKey == null ? Optional.empty()
					: sameKey(idempotencyKey, submission, guestPassword);
			return winner.map(found -> new InquiryCreation(InquiryResponse.from(found), true)).orElseThrow(() -> e);
		}
	}

	/** 같은 키로 접수한 건. 보존 기간이 지난 키는 비우고, 내용이 다르면 409(IDEMPOTENCY_KEY_CONFLICT) */
	private Optional<Inquiry> sameKey(String idempotencyKey, Inquiry submission, String guestPassword) {
		inquiryRepository.releaseIdempotencyKey(idempotencyKey, LocalDateTime.now().minus(IDEMPOTENCY_RETENTION));
		Optional<Inquiry> found = inquiryRepository.findByIdempotencyKey(idempotencyKey);
		if (found.isPresent() && !sameSubmission(found.get(), submission, guestPassword)) {
			throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_CONFLICT);
		}
		return found;
	}

	private Optional<Inquiry> recentDuplicate(Inquiry submission, String guestPassword) {
		LocalDateTime since = LocalDateTime.now().minus(DUPLICATE_WINDOW);
		PageRequest recent = PageRequest.of(0, DUPLICATE_CANDIDATES);
		List<Inquiry> candidates = submission.getMemberId() != null
				? inquiryRepository.findRecentByMember(submission.getMemberId(), since, recent)
				: inquiryRepository.findRecentGuest(since, submission.getContactPhone(), submission.getContactEmail(),
						recent);
		return candidates.stream().filter(candidate -> sameSubmission(candidate, submission, guestPassword)).findFirst();
	}

	private boolean sameSubmission(Inquiry stored, Inquiry submission, String guestPassword) {
		return stored.sameSubmission(submission.getMemberId(), submission.getInquiryType(), submission.getTitle(),
				submission.getContent(), submission.getContactPhone(), submission.getContactEmail())
				&& sameGuestPassword(stored.getGuestPasswordHash(), guestPassword);
	}

	private boolean sameGuestPassword(String storedHash, String guestPassword) {
		return storedHash == null || guestPassword == null ? storedHash == null && guestPassword == null
				: passwordEncoder.matches(guestPassword, storedHash);
	}

	/**
	 * 내 1:1 문의 취소(#299). 답변 전 문의만 지운다. 남의 문의·비회원으로 접수한 문의·없는 문의는 404, 답변이 달린 문의는 409다.
	 * 조건을 확인하고 지우는 일을 쿼리 하나로 해서 관리자 답변과 겹쳐도 답변이 달린 문의는 지워지지 않는다.
	 */
	@Transactional
	public void cancelMyInquiry(Long memberId, Long inquiryId) {
		if (inquiryRepository.deleteByIdAndMemberIdAndStatus(inquiryId, memberId, InquiryStatus.RECEIVED) == 1) {
			return;
		}
		boolean mine = inquiryRepository.findById(inquiryId)
				.filter(inquiry -> memberId.equals(inquiry.getMemberId()))
				.isPresent();
		throw new BusinessException(mine ? ErrorCode.INQUIRY_ANSWERED : ErrorCode.INQUIRY_NOT_FOUND);
	}

	/**
	 * @param response 접수 결과
	 * @param replayed 새로 접수하지 않고 처음 접수 건을 돌려줬는지(Idempotency-Replayed 헤더)
	 */
	public record InquiryCreation(InquiryResponse response, boolean replayed) {
	}

	/** 내 1:1 문의 하나(#234). 남의 문의나 비회원으로 접수한 문의는 404 */
	public InquiryResponse getMyInquiry(Long memberId, Long inquiryId) {
		return inquiryRepository.findById(inquiryId)
				.filter(inquiry -> memberId.equals(inquiry.getMemberId()))
				.map(InquiryResponse::from)
				.orElseThrow(() -> new BusinessException(ErrorCode.INQUIRY_NOT_FOUND));
	}

	/** 본인이 로그인 상태로 접수한 문의만 조회된다. */
	public PageResponse<InquiryResponse> getMyInquiries(Long memberId, Pageable pageable) {
		SortValidator.requireAllowed(pageable, Set.of("id", "createdAt"));
		return PageResponse.from(inquiryRepository.findByMemberId(memberId, pageable).map(InquiryResponse::from));
	}
}
