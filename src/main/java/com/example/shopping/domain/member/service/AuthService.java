package com.example.shopping.domain.member.service;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import com.example.shopping.domain.audit.service.AdminAuditLogService;
import com.example.shopping.domain.consent.service.ConsentService;
import com.example.shopping.domain.member.dto.AuthTokens;
import com.example.shopping.domain.member.dto.request.LoginRequest;
import com.example.shopping.domain.member.dto.request.SignupRequest;
import com.example.shopping.domain.member.dto.response.SignupResponse;
import com.example.shopping.domain.member.entity.Member;
import com.example.shopping.domain.member.entity.MemberRole;
import com.example.shopping.domain.member.entity.MemberStatus;
import com.example.shopping.domain.member.entity.RefreshToken;
import com.example.shopping.domain.member.repository.MemberRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.security.AdminSecurityProperties;
import com.example.shopping.global.security.JwtTokenProvider;
import com.example.shopping.global.validation.ContactFormats;

/**
 * 비밀번호 해시 계산이 느리므로 그동안 DB 커넥션을 잡고 있지 않도록
 * 메서드 전체를 트랜잭션으로 묶지 않고 리포지토리 호출 단위로만 DB에 접근한다.
 */
@Service
public class AuthService {

	private static final Logger log = LoggerFactory.getLogger(AuthService.class);

	// 관리자 로그인 감사 로그의 요약
	private static final String ADMIN_LOGIN_SUCCEEDED = "관리자 로그인 성공";
	private static final String ADMIN_LOGIN_ENROLLED = "관리자 OTP 등록·로그인 성공";
	private static final String ADMIN_LOGIN_FAILED = "관리자 로그인 실패";
	private static final String ADMIN_PASSWORD_VERIFIED = "관리자 비밀번호 확인(OTP 대기)";
	private static final String ADMIN_OTP_FAILED = "관리자 OTP 확인 실패";
	private static final String ADMIN_MEMBER_LOGIN_REJECTED = "관리자 계정 앱 로그인 시도(거절)";

	private final MemberRepository memberRepository;
	private final PasswordEncoder passwordEncoder;
	private final EmailVerificationService emailVerificationService;
	private final TransactionTemplate transactionTemplate;
	private final boolean signupEmailVerificationRequired;
	private final JwtTokenProvider jwtTokenProvider;
	private final RefreshTokenService refreshTokenService;
	private final AccessTokenService accessTokenService;
	private final AdminAuditLogService auditLogService;
	private final LoginAttemptLimiter loginAttemptLimiter;
	private final ConsentService consentService;
	private final AdminMfaService adminMfaService;
	private final AdminSecurityProperties adminSecurity;

	// 없는 이메일로 로그인해도 해시 비교를 한 번 수행해, 응답 시간으로 가입 여부를 추측하지 못하게 한다.
	private final String dummyPasswordHash;

	public AuthService(EmailVerificationService emailVerificationService, TransactionTemplate transactionTemplate,
			@org.springframework.beans.factory.annotation.Value("${app.auth.signup-email-verification-required:false}")
			boolean signupEmailVerificationRequired,
			MemberRepository memberRepository, PasswordEncoder passwordEncoder,
			JwtTokenProvider jwtTokenProvider, RefreshTokenService refreshTokenService,
			AccessTokenService accessTokenService, AdminAuditLogService auditLogService,
			LoginAttemptLimiter loginAttemptLimiter, ConsentService consentService, AdminMfaService adminMfaService,
			AdminSecurityProperties adminSecurity) {
		this.memberRepository = memberRepository;
		this.passwordEncoder = passwordEncoder;
		this.emailVerificationService = emailVerificationService;
		this.transactionTemplate = transactionTemplate;
		this.signupEmailVerificationRequired = signupEmailVerificationRequired;
		this.jwtTokenProvider = jwtTokenProvider;
		this.refreshTokenService = refreshTokenService;
		this.accessTokenService = accessTokenService;
		this.auditLogService = auditLogService;
		this.loginAttemptLimiter = loginAttemptLimiter;
		this.consentService = consentService;
		this.adminMfaService = adminMfaService;
		this.adminSecurity = adminSecurity;
		this.dummyPasswordHash = passwordEncoder.encode("dummy-password-for-timing");
	}

	/**
	 * 이메일 인증 토큰을 주면 인증을 확인하고 한 번 쓴다. 인증이 필수(SIGNUP_EMAIL_VERIFICATION_REQUIRED=true)인데 없으면 400.
	 * 토큰 사용과 가입 저장은 한 트랜잭션이라 가입이 실패하면 토큰을 다시 쓸 수 있다.
	 * 토큰을 주면 이미 가입된 이메일인지(409)는 토큰을 확인한 뒤에만 알려 준다. 그래서 인증을 필수로 하면 메일함 주인만
	 * 가입 여부를 알 수 있다(#140). 인증이 필수가 아니면 토큰 없는 가입 요청의 409로 가입 여부를 알 수 있다.
	 */
	public SignupResponse signup(SignupRequest request) {
		String email = ContactFormats.loginEmail(request.email());
		String token = request.emailVerificationToken();
		boolean withToken = StringUtils.hasText(token);
		if (signupEmailVerificationRequired && !withToken) {
			throw new BusinessException(ErrorCode.EMAIL_VERIFICATION_REQUIRED);
		}
		if (!withToken && memberRepository.existsByEmail(email)) {
			throw new BusinessException(ErrorCode.EMAIL_ALREADY_EXISTS);
		}

		String phone = ContactFormats.phone(request.phone());
		Member member = Member.create(email, passwordEncoder.encode(request.password()), request.name().trim(), phone);
		try {
			return transactionTemplate.execute(status -> {
				if (withToken) {
					emailVerificationService.consumeSignupToken(email, token);
					if (memberRepository.existsByEmail(email)) {
						throw new BusinessException(ErrorCode.EMAIL_ALREADY_EXISTS);
					}
					member.markEmailVerified(LocalDateTime.now());
				}
				Member saved = memberRepository.saveAndFlush(member);
				consentService.recordSignup(saved.getId(), Boolean.TRUE.equals(request.marketingAgreed()));
				return SignupResponse.from(saved);
			});
		} catch (DataIntegrityViolationException e) {
			// 같은 이메일로 동시에 가입 요청이 들어오면 위의 중복 검사를 둘 다 통과하므로 유니크 제약이 최종 방어선이다.
			throw new BusinessException(ErrorCode.EMAIL_ALREADY_EXISTS);
		}
	}

	/**
	 * 앱 로그인. 회원 계정만 받는다. 관리자는 웹 로그인으로 들어온다(#163, #252).
	 *
	 * @param clientIp 서버가 확인한 클라이언트 IP. 로봇 확인 서비스가 토큰을 받은 IP와 비교한다.
	 */
	public AuthTokens login(LoginRequest request, String clientIp) {
		return issueTokens(authenticate(request, clientIp, false), RefreshTokenService.newFamilyId());
	}

	/**
	 * 웹 로그인(#252). 회원과 관리자를 모두 받고, 계정의 권한으로 세션 종류를 정한다.
	 * 회원은 회원 세션을, 관리자는 관리자 세션(30분 미사용·8시간, #164)을 받는다. 관리자 OTP를 켰으면(ADMIN_MFA_REQUIRED)
	 * 토큰 대신 OTP 확인용 1회용 토큰을 주고, 로그인은 verifyAdminMfa에서 끝난다.
	 * 관리자 계정의 각 단계 성공·실패는 감사 로그에 남긴다. 기록에 실패해도 로그인 결과는 바꾸지 않는다.
	 */
	public WebLoginResult webLogin(LoginRequest request, String clientIp) {
		Member member = authenticate(request, clientIp, true);
		if (!member.getRole().canAccessAdminApi()) {
			return new WebLoginResult(member.getRole(), issueTokens(member, RefreshTokenService.newFamilyId()), false,
					null);
		}
		if (adminMfaService.isRequiredFor(member)) {
			AdminMfaService.Challenge challenge = adminMfaService.start(member);
			recordAdminLogin(member.getId(), clientIp, null, 200, ADMIN_PASSWORD_VERIFIED);
			return new WebLoginResult(member.getRole(), null, true, challenge);
		}
		AuthTokens tokens = issueAdminTokens(member, newAdminSessionExpiry(), RefreshTokenService.newFamilyId());
		recordAdminLogin(member.getId(), clientIp, null, 200, ADMIN_LOGIN_SUCCEEDED);
		return new WebLoginResult(member.getRole(), tokens, true, null);
	}

	/** 관리자 로그인 2단계(OTP). 코드를 확인하고 토큰을 준다. 처음 넣은 코드면 OTP 등록도 이때 끝난다. */
	public AuthTokens verifyAdminMfa(String mfaToken, String code, String clientIp) {
		Member admin = adminMfaService.challengedAdmin(mfaToken);
		boolean enrolled;
		try {
			enrolled = adminMfaService.verify(mfaToken, code);
		} catch (BusinessException e) {
			recordAdminLogin(null, clientIp, admin.getEmail(), e.getErrorCode().getStatus().value(), ADMIN_OTP_FAILED);
			throw e;
		}
		AuthTokens tokens = issueAdminTokens(admin, newAdminSessionExpiry(), RefreshTokenService.newFamilyId());
		recordAdminLogin(admin.getId(), clientIp, null, 200, enrolled ? ADMIN_LOGIN_ENROLLED : ADMIN_LOGIN_SUCCEEDED);
		return tokens;
	}

	private void recordAdminLogin(Long memberId, String clientIp, String email, int status, String summary) {
		try {
			auditLogService.recordAdminLogin(memberId, clientIp, email, status, summary);
		} catch (RuntimeException e) {
			log.error("관리자 로그인 감사 로그 저장 실패: member={}, ip={}, status={}", memberId, clientIp, status, e);
		}
	}

	/** 회원 Refresh 토큰으로 Access 토큰을 다시 발급한다. Refresh 토큰도 새것으로 교체된다. */
	public AuthTokens refresh(String refreshToken) {
		return refresh(refreshToken, false);
	}

	/** 관리자 Refresh 토큰으로 Access 토큰을 다시 발급한다. Refresh 토큰도 새것으로 교체된다. */
	public AuthTokens adminRefresh(String refreshToken) {
		return refresh(refreshToken, true);
	}

	/**
	 * 회원 재발급은 관리자 토큰을, 관리자 재발급은 회원 토큰을 주지 않는다(#163). 관리자 계정은 웹 로그인에서 관리자 세션만 받고(#252),
	 * 권한을 바꾸면 토큰 버전이 올라 이전 Refresh 토큰을 쓸 수 없으므로, 토큰 주인의 지금 권한이 그 세션의 종류다.
	 */
	private AuthTokens refresh(String refreshToken, boolean adminSession) {
		RefreshToken consumed = refreshTokenService.consume(refreshToken);
		Member member = memberRepository.findById(consumed.getMemberId())
				.filter(m -> m.getStatus() == MemberStatus.ACTIVE)
				.filter(m -> m.getRole().canAccessAdminApi() == adminSession)
				.orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
		if (consumed.getTokenVersion() != member.getAccessTokenVersion()) {
			throw new BusinessException(ErrorCode.UNAUTHORIZED);
		}
		AuthTokens tokens;
		if (!adminSession) {
			tokens = issueTokens(member, consumed.getFamilyId());
		} else {
			// 관리자 세션은 로그인할 때 정한 종료 시각을 넘기지 못한다(#164). 이 값이 없는 토큰(#164 전에 받은 것)은 받지 않는다.
			if (consumed.getSessionExpiresAt() == null) {
				throw new BusinessException(ErrorCode.UNAUTHORIZED);
			}
			tokens = issueAdminTokens(member, consumed.getSessionExpiresAt(), consumed.getFamilyId());
		}
		// 새 토큰을 넣는 사이 로그아웃·탈퇴로 세션이 끝났으면 새 토큰을 지우고 401이다(#298).
		refreshTokenService.confirmNotRevoked(consumed);
		return tokens;
	}

	/**
	 * 로그아웃(#298). 보낸 Refresh 토큰이나 Access 토큰이 속한 로그인 세션을 끝낸다. 그 세션에서 재발급된 Refresh 토큰을 모두 지우고,
	 * 그 세션의 Access 토큰은 수명이 끝날 때까지 거절한다. 다른 기기의 로그인은 그대로다. 모르는 토큰·이미 끝난 세션이어도 성공한다.
	 */
	public void logout(String refreshToken, String authorizationHeader) {
		Set<String> sessions = new LinkedHashSet<>();
		accessTokenService.revokeIfValid(authorizationHeader).ifPresent(sessions::add);
		refreshTokenService.revoke(refreshToken).ifPresent(sessions::add);
		for (String sessionId : sessions) {
			refreshTokenService.revokeFamily(sessionId);
			accessTokenService.revokeSession(sessionId);
		}
	}

	/**
	 * 웹 로그인은 회원·관리자 계정을 모두 받고(#252), 앱 로그인은 회원 계정만 받는다(#163). 앱 로그인에 관리자 계정이면
	 * 비밀번호가 맞아도 틀린 것과 똑같이 응답하고 실패 횟수도 센다. 맞았을 때 횟수를 지우면 로봇 확인 요구가 풀리는 것으로
	 * 비밀번호가 맞았는지 알 수 있다. 관리자 계정을 대상으로 한 실패는 감사 로그에 남긴다.
	 *
	 * @param acceptAdmin 관리자 계정을 받을지(웹 로그인)
	 */
	private Member authenticate(LoginRequest request, String clientIp, boolean acceptAdmin) {
		String email = ContactFormats.loginEmail(request.email());
		Member member = memberRepository.findByEmail(email).orElse(null);
		boolean adminAccount = member != null && member.getRole().canAccessAdminApi();
		try {
			loginAttemptLimiter.checkAllowed(email, request.captchaToken(), clientIp);

			String passwordHash = member == null ? dummyPasswordHash : member.getPasswordHash();
			boolean passwordMatches = passwordEncoder.matches(request.password(), passwordHash);

			// 이메일이 없는 경우와 비밀번호가 틀린 경우를 구분해서 알려주지 않고, 둘 다 실패 횟수를 센다.
			if (member == null || member.getStatus() == MemberStatus.WITHDRAWN || !passwordMatches
					|| (adminAccount && !acceptAdmin)) {
				loginAttemptLimiter.recordFailure(email);
				throw new BusinessException(ErrorCode.LOGIN_FAILED);
			}
			loginAttemptLimiter.reset(email);
			// 계정 상태는 본인 확인(비밀번호 일치)이 끝난 뒤에만 알려준다.
			if (member.getStatus() == MemberStatus.SUSPENDED) {
				throw new BusinessException(ErrorCode.ACCOUNT_SUSPENDED);
			}
			return member;
		} catch (BusinessException e) {
			if (adminAccount) {
				recordAdminLogin(null, clientIp, email, e.getErrorCode().getStatus().value(),
						acceptAdmin ? ADMIN_LOGIN_FAILED : ADMIN_MEMBER_LOGIN_REJECTED);
			}
			throw e;
		}
	}

	/** 다른 방법으로 본인을 확인한 회원(카카오·구글 로그인, #225)에게 회원 토큰을 준다. 상태·권한은 부르는 쪽이 확인한다. */
	AuthTokens issueMemberTokens(Member member) {
		return issueTokens(member, RefreshTokenService.newFamilyId());
	}

	/** @param sessionId 로그인 세션(Refresh 토큰 계열) ID. 로그인이면 새 ID, 재발급이면 사용한 토큰의 계열 */
	private AuthTokens issueTokens(Member member, String sessionId) {
		String refreshToken = refreshTokenService.issue(member.getId(), member.getAccessTokenVersion(), sessionId);
		return new AuthTokens(accessToken(member, sessionId), jwtTokenProvider.accessTokenExpiry(), refreshToken,
				refreshTokenService.memberTokenLifetimeSeconds());
	}

	/** 관리자 세션: 30분 동안 재발급하지 않거나 로그인한 지 8시간이 지나면 끝난다(security.admin, #164). */
	private AuthTokens issueAdminTokens(Member admin, LocalDateTime sessionExpiresAt, String sessionId) {
		RefreshTokenService.IssuedToken refreshToken = refreshTokenService.issueAdmin(admin.getId(),
				admin.getAccessTokenVersion(), sessionExpiresAt, adminSecurity.sessionIdleTimeout(), sessionId);
		return new AuthTokens(accessToken(admin, sessionId), jwtTokenProvider.accessTokenExpiry(), refreshToken.token(),
				refreshToken.expiresIn());
	}

	private String accessToken(Member member, String sessionId) {
		return jwtTokenProvider.createAccessToken(member.getId(), member.getRole().name(),
				member.getAccessTokenVersion(), sessionId);
	}

	private LocalDateTime newAdminSessionExpiry() {
		return LocalDateTime.now().plus(adminSecurity.sessionMaxLifetime());
	}

	/**
	 * 웹 로그인 결과(#252). tokens와 mfaChallenge 중 하나만 있다.
	 *
	 * @param role         로그인한 계정의 권한
	 * @param tokens       바로 준 토큰(OTP를 요구하면 null)
	 * @param adminSession 관리자 세션인지(관리자 Refresh 쿠키를 준다)
	 * @param mfaChallenge OTP를 요구할 때 OTP 확인용 1회용 토큰
	 */
	public record WebLoginResult(MemberRole role, AuthTokens tokens, boolean adminSession,
			AdminMfaService.Challenge mfaChallenge) {
	}

}
