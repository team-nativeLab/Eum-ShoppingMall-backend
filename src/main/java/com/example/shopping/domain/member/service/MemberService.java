package com.example.shopping.domain.member.service;

import java.time.LocalDateTime;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import com.example.shopping.domain.consent.dto.response.MarketingConsentResponse;
import com.example.shopping.domain.consent.service.ConsentService;
import com.example.shopping.domain.member.dto.request.BusinessProfileRequest;
import com.example.shopping.domain.member.dto.response.AdminMeResponse;
import com.example.shopping.domain.member.dto.response.BusinessProfileResponse;
import com.example.shopping.domain.member.dto.response.MeResponse;
import com.example.shopping.domain.member.dto.request.PasswordChangeRequest;
import com.example.shopping.domain.member.dto.request.ProfileUpdateRequest;
import com.example.shopping.domain.member.dto.response.WithdrawalCheckResponse;
import com.example.shopping.domain.member.entity.BusinessRegistrationNumber;
import com.example.shopping.domain.member.entity.Member;
import com.example.shopping.domain.member.entity.MemberStatus;
import com.example.shopping.domain.member.repository.MemberAddressRepository;
import com.example.shopping.domain.notification.repository.MemberNotificationRepository;
import com.example.shopping.domain.notification.repository.NotificationSettingRepository;
import com.example.shopping.domain.notification.repository.PushTokenRepository;
import com.example.shopping.domain.member.repository.MemberRepository;
import com.example.shopping.domain.cart.repository.CartItemRepository;
import com.example.shopping.domain.order.repository.OrderRepository;
import com.example.shopping.domain.wishlist.repository.WishlistItemRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.security.MemberTokenStateCache;

import lombok.RequiredArgsConstructor;

/** 로그인한 회원 본인의 정보. 비밀번호 해시 계산 동안 DB 커넥션을 잡지 않도록 메서드를 트랜잭션으로 묶지 않는다. */
@Service
@RequiredArgsConstructor
public class MemberService {

	private final MemberRepository memberRepository;
	private final PasswordEncoder passwordEncoder;
	private final RefreshTokenService refreshTokenService;
	private final CartItemRepository cartItemRepository;
	private final MemberAddressRepository memberAddressRepository;
	private final OrderRepository orderRepository;
	private final MemberTokenStateCache memberTokenStateCache;
	private final SocialAuthService socialAuthService;
	private final ConsentService consentService;
	private final WishlistItemRepository wishlistItemRepository;
	private final MemberNotificationRepository memberNotificationRepository;
	private final PushTokenRepository pushTokenRepository;
	private final NotificationSettingRepository notificationSettingRepository;
	private final TransactionTemplate transactionTemplate;

	/** 관리자 세션 복원(#248). 관리자 API 권한은 토큰으로 확인하고, 그 사이 역할이 바뀌었으면 막는다. */
	public AdminMeResponse getAdminMe(Long memberId) {
		Member member = findActive(memberId);
		if (!member.getRole().canAccessAdminApi()) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		return AdminMeResponse.from(member);
	}

	public MeResponse getMe(Long memberId) {
		return MeResponse.of(findActive(memberId), consentService.marketingAgreed(memberId));
	}

	/** 이름만 바꾼다. 연락처는 이 API로 바꾸지 않는다(본인인증 없이 바꾸지 않도록 2026-12-01에 뺐다). */
	public MeResponse updateProfile(Long memberId, ProfileUpdateRequest request) {
		if (request.phone() != null) {
			throw new BusinessException(ErrorCode.PROFILE_PHONE_NOT_EDITABLE);
		}
		Member member = findActive(memberId);
		String name = request.name() == null ? null : request.name().trim();
		member.updateProfile(name, null);
		return MeResponse.of(memberRepository.save(member), consentService.marketingAgreed(memberId));
	}

	/** 마케팅 정보 수신 동의·철회(#229). 이메일·카카오·구글 가입 회원 모두 같다. */
	public MarketingConsentResponse changeMarketingConsent(Long memberId, boolean agreed) {
		findActive(memberId);
		return consentService.changeMarketing(memberId, agreed);
	}

	/** 비밀번호를 바꾸면 다른 기기에 남아 있는 로그인(Refresh 토큰)을 모두 끊는다. 비밀번호가 유출됐을 때를 대비한 조치다. */
	public void changePassword(Long memberId, PasswordChangeRequest request) {
		Member member = findActive(memberId);
		// 카카오·구글로만 가입해 비밀번호가 없으면 비밀번호 찾기(이메일 인증)로 정한다(#225).
		if (!member.hasPassword()) {
			throw new BusinessException(ErrorCode.PASSWORD_NOT_SET);
		}
		if (!passwordEncoder.matches(request.currentPassword(), member.getPasswordHash())) {
			throw new BusinessException(ErrorCode.CURRENT_PASSWORD_MISMATCH);
		}
		if (request.newPassword().equals(request.currentPassword())) {
			throw new BusinessException(ErrorCode.PASSWORD_NOT_CHANGED);
		}
		member.changePassword(passwordEncoder.encode(request.newPassword()));
		memberRepository.save(member);
		memberTokenStateCache.refresh(member);
		refreshTokenService.revokeAll(memberId);
	}

	@org.springframework.transaction.annotation.Transactional
	/**
	 * 비밀번호가 있는 계정은 현재 비밀번호를 확인한다. 카카오·구글로만 가입해 비밀번호가 없는 계정은 로그인(Access 토큰)만으로 탈퇴한다.
	 * 카카오·구글 연결을 지우고, 탈퇴가 끝나면 제공자 쪽 연결도 끊는다(#225).
	 */
	/** 탈퇴하기 전 확인(#234). 탈퇴 요청과 같은 기준으로 센다. */
	public WithdrawalCheckResponse withdrawalCheck(Long memberId) {
		Member member = findActive(memberId);
		long activeOrders = orderRepository.countOrdersBlockingWithdrawal(memberId);
		return new WithdrawalCheckResponse(activeOrders == 0, activeOrders, member.hasPassword());
	}

	/**
	 * 비밀번호는 트랜잭션 밖에서 확인하고(해시 계산 동안 DB 커넥션을 잡지 않는다), 진행 중 주문 확인·회원 데이터 삭제·탈퇴 처리는
	 * 한 트랜잭션으로 묶는다. 중간에 실패하면 아무것도 지우지 않고, 카카오·구글 연결 끊기는 커밋된 뒤에 부른다.
	 *
	 * @param reason 탈퇴 사유(#234). 화면의 선택지 문구. 상세는 reasonDetail
	 */
	public void withdraw(Long memberId, String password, String reason, String reasonDetail) {
		Member member = findActive(memberId);
		if (member.hasPassword() && (!StringUtils.hasText(password)
				|| !passwordEncoder.matches(password, member.getPasswordHash()))) {
			throw new BusinessException(ErrorCode.CURRENT_PASSWORD_MISMATCH);
		}
		Member withdrawn = transactionTemplate.execute(status -> {
			if (orderRepository.countOrdersBlockingWithdrawal(memberId) > 0) {
				throw new BusinessException(ErrorCode.ACCOUNT_HAS_ACTIVE_ORDERS);
			}
			cartItemRepository.deleteAllByMemberId(memberId);
			memberAddressRepository.deleteAllByMemberId(memberId);
			wishlistItemRepository.deleteAllByMemberId(memberId);
			memberNotificationRepository.deleteAllByMemberId(memberId);
			pushTokenRepository.deleteAllByMemberId(memberId);
			notificationSettingRepository.deleteByMemberId(memberId);
			socialAuthService.unlinkAllForWithdrawal(memberId);
			// 위 삭제 쿼리가 영속성 컨텍스트를 비우므로 회원을 다시 읽어 바꾼다.
			Member current = findActive(memberId);
			current.withdraw(text(reason), text(reasonDetail));
			return memberRepository.save(current);
		});
		memberTokenStateCache.refresh(withdrawn);
		refreshTokenService.revokeAll(memberId);
	}

	/** 토큰이 유효해도 그사이 탈퇴·정지된 계정이면 거절한다. */
	/**
	 * 사업자 회원 신청·수정(#283). 적립금처럼 다른 요청이 바꾸는 칸을 덮어쓰지 않도록 회원 행을 잠그고 바꾼다.
	 * 사업자등록번호는 로그에 남기지 않는다.
	 */
	@Transactional
	public BusinessProfileResponse requestBusiness(Long memberId, BusinessProfileRequest request) {
		String number = BusinessRegistrationNumber.normalize(request.businessRegistrationNumber());
		if (!BusinessRegistrationNumber.isValid(number)) {
			throw new BusinessException(ErrorCode.BUSINESS_REGISTRATION_NUMBER_INVALID);
		}
		Member member = findActiveForUpdate(memberId);
		member.requestBusiness(number, request.companyName().trim(), request.representative().trim(),
				LocalDateTime.now());
		return BusinessProfileResponse.from(member);
	}

	/** 사업자 회원 신청 취소·해지(#283). 사업자 회원 할인도 멈춘다. */
	@Transactional
	public void cancelBusiness(Long memberId) {
		Member member = findActiveForUpdate(memberId);
		if (member.getBusinessStatus() == null) {
			throw new BusinessException(ErrorCode.BUSINESS_PROFILE_NOT_FOUND);
		}
		member.clearBusiness();
	}

	private Member findActiveForUpdate(Long memberId) {
		return memberRepository.findByIdForUpdate(memberId)
				.filter(member -> member.getStatus() == MemberStatus.ACTIVE)
				.orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
	}

	private Member findActive(Long memberId) {
		return memberRepository.findById(memberId)
				.filter(member -> member.getStatus() == MemberStatus.ACTIVE)
				.orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
	}

	private static String text(String value) {
		return StringUtils.hasText(value) ? value.trim() : null;
	}
}
