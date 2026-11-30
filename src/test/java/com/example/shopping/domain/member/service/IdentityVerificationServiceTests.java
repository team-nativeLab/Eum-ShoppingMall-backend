package com.example.shopping.domain.member.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;

import com.example.shopping.domain.member.identity.IdentityVerificationClient;
import com.example.shopping.domain.member.repository.IdentityVerificationUseRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

/** 회원가입의 휴대폰 본인인증 필수 설정(#239) */
class IdentityVerificationServiceTests {

	private final IdentityVerificationClient client = mock(IdentityVerificationClient.class);
	private final IdentityVerificationUseRepository repository = mock(IdentityVerificationUseRepository.class);

	@Test
	void 필수로_하면_본인인증_없는_가입을_막고_아니면_본인인증_없이_가입한다() {
		IdentityVerificationService required = new IdentityVerificationService(client, repository, true);
		assertThatThrownBy(() -> required.fetchForSignup(" "))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.IDENTITY_VERIFICATION_REQUIRED));

		IdentityVerificationService optional = new IdentityVerificationService(client, repository, false);
		assertThat(optional.fetchForSignup(null)).isNull();
		verify(client, never()).fetch(org.mockito.ArgumentMatchers.anyString());
	}
}
