package com.example.shopping.domain.member.service;

import java.time.LocalDateTime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.example.shopping.domain.member.entity.IdentityVerificationPurpose;
import com.example.shopping.domain.member.entity.IdentityVerificationUse;
import com.example.shopping.domain.member.identity.IdentityVerificationClient;
import com.example.shopping.domain.member.identity.VerifiedIdentity;
import com.example.shopping.domain.member.repository.IdentityVerificationUseRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

/**
 * 휴대폰 본인인증(#239). 대행사 조회(fetch)는 DB 트랜잭션 밖에서 하고, 한 번 쓴 기록(consume)은 그 본인인증을 쓰는 작업과
 * 같은 트랜잭션에서 남긴다. 작업이 실패하면 기록도 남지 않아 같은 인증으로 다시 시도할 수 있다.
 */
@Service
public class IdentityVerificationService {

	private final IdentityVerificationClient client;
	private final IdentityVerificationUseRepository useRepository;
	private final boolean requiredForSignup;

	public IdentityVerificationService(IdentityVerificationClient client,
			IdentityVerificationUseRepository useRepository,
			@Value("${app.auth.signup-identity-verification-required:false}") boolean requiredForSignup) {
		this.client = client;
		this.useRepository = useRepository;
		this.requiredForSignup = requiredForSignup;
	}

	/** 대행사에서 본인인증 결과를 확인한다. 트랜잭션 밖에서 부른다. */
	public VerifiedIdentity fetch(String identityVerificationId) {
		if (!client.configured()) {
			throw new BusinessException(ErrorCode.IDENTITY_VERIFICATION_NOT_CONFIGURED);
		}
		return client.fetch(identityVerificationId);
	}

	/**
	 * 회원가입의 본인인증. 보냈으면 확인한 결과를, 안 보냈으면 null을 준다.
	 * 본인인증을 필수로 했으면(SIGNUP_IDENTITY_VERIFICATION_REQUIRED=true) 안 보낸 가입은 400(IDENTITY_VERIFICATION_REQUIRED)
	 */
	public VerifiedIdentity fetchForSignup(String identityVerificationId) {
		if (!StringUtils.hasText(identityVerificationId)) {
			if (requiredForSignup) {
				throw new BusinessException(ErrorCode.IDENTITY_VERIFICATION_REQUIRED);
			}
			return null;
		}
		return fetch(identityVerificationId);
	}

	/** 본인인증을 쓴 것으로 남긴다. 이미 쓴 본인인증이면 409(IDENTITY_VERIFICATION_ALREADY_USED) */
	@Transactional(propagation = Propagation.MANDATORY)
	public void consume(VerifiedIdentity identity, IdentityVerificationPurpose purpose) {
		if (useRepository.existsByVerificationId(identity.verificationId())) {
			throw new BusinessException(ErrorCode.IDENTITY_VERIFICATION_ALREADY_USED);
		}
		useRepository.saveAndFlush(IdentityVerificationUse.of(identity.verificationId(), purpose, LocalDateTime.now()));
	}
}
