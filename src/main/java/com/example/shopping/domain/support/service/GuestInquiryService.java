package com.example.shopping.domain.support.service;

import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.example.shopping.domain.support.dto.response.InquiryResponse;
import com.example.shopping.domain.support.entity.Inquiry;
import com.example.shopping.domain.support.entity.InquiryStatus;
import com.example.shopping.domain.support.repository.InquiryRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

/**
 * 비회원이 문의번호와 접수 때 정한 비밀번호로 자기 1:1 문의를 조회·취소한다(#303).
 * 없는 문의, 회원 문의, 비밀번호 없이 접수한 문의, 틀린 비밀번호는 모두 404로 같게 응답하고 응답 시간도 비슷하게 맞춰,
 * 이어지는 번호인 문의번호를 넣어 보며 문의가 있는지 알아내지 못하게 한다.
 * 느린 비밀번호 비교(BCrypt) 동안 DB 연결을 잡고 있지 않도록 트랜잭션을 열지 않는다.
 */
@Service
public class GuestInquiryService {

	private final InquiryRepository inquiryRepository;
	private final PasswordEncoder passwordEncoder;
	private final GuestInquiryGuard guard;
	private final String dummyPasswordHash;

	public GuestInquiryService(InquiryRepository inquiryRepository, PasswordEncoder passwordEncoder,
			GuestInquiryGuard guard) {
		this.inquiryRepository = inquiryRepository;
		this.passwordEncoder = passwordEncoder;
		this.guard = guard;
		this.dummyPasswordHash = passwordEncoder.encode("dummy-password-for-timing");
	}

	public InquiryResponse lookup(Long inquiryId, String password) {
		return InquiryResponse.from(authenticate(inquiryId, password));
	}

	/** 답변 전 문의만 지운다. 확인한 뒤 관리자가 답변해도 지워지지 않도록 상태를 삭제 쿼리의 조건으로 다시 확인한다. */
	public void cancel(Long inquiryId, String password) {
		authenticate(inquiryId, password);
		if (inquiryRepository.deleteGuestByIdAndStatus(inquiryId, InquiryStatus.RECEIVED) == 0) {
			throw new BusinessException(inquiryRepository.existsById(inquiryId) ? ErrorCode.INQUIRY_ANSWERED
					: ErrorCode.INQUIRY_NOT_FOUND);
		}
	}

	private Inquiry authenticate(Long inquiryId, String password) {
		guard.checkPasswordAllowed(inquiryId);
		Optional<Inquiry> found = inquiryRepository.findById(inquiryId)
				.filter(inquiry -> inquiry.getMemberId() == null && inquiry.getGuestPasswordHash() != null);
		boolean matches = passwordEncoder.matches(password,
				found.map(Inquiry::getGuestPasswordHash).orElse(dummyPasswordHash));
		if (found.isEmpty() || !matches) {
			guard.recordPasswordFailure(inquiryId);
			throw new BusinessException(ErrorCode.INQUIRY_NOT_FOUND);
		}
		guard.resetPasswordFailures(inquiryId);
		return found.get();
	}
}
