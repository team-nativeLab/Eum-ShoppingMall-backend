package com.example.shopping.domain.benefit.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.benefit.dto.request.AdminCouponRequest;
import com.example.shopping.domain.benefit.dto.response.CouponOfferResponse;
import com.example.shopping.domain.benefit.dto.response.MyCouponResponse;
import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponIssueMethod;
import com.example.shopping.domain.benefit.entity.MemberCoupon;
import com.example.shopping.domain.benefit.entity.MemberCouponStatus;
import com.example.shopping.domain.benefit.repository.CouponRepository;
import com.example.shopping.domain.benefit.repository.MemberCouponRepository;
import com.example.shopping.domain.member.entity.Member;
import com.example.shopping.domain.member.entity.MemberStatus;
import com.example.shopping.domain.member.repository.MemberRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 회원 쿠폰(#256): 내 쿠폰, 받을 수 있는 쿠폰, 받기, 코드 등록.
 * 자동 발급(AUTOMATIC) 쿠폰은 회원이 내 쿠폰이나 받을 수 있는 쿠폰을 열 때 아직 받지 않은 것을 발급한다.
 * 발급은 회원 행을 잠그고 해서(한 회원의 동시 요청을 한 줄로 세움) 같은 쿠폰이 두 번 발급되지 않고,
 * 발급 수 제한은 조건부 UPDATE로 지킨다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CouponService {

	private final CouponRepository couponRepository;
	private final MemberCouponRepository memberCouponRepository;
	private final MemberRepository memberRepository;

	/** 받은 쿠폰. 최근에 받은 것부터. status가 null이면 모두 */
	public List<MyCouponResponse> myCoupons(Long memberId, MemberCouponStatus status) {
		grantAutomaticCoupons(memberId);
		LocalDateTime now = LocalDateTime.now();
		return memberCouponRepository.findByMemberIdOrderByIdDesc(memberId).stream()
				.map(memberCoupon -> MyCouponResponse.of(memberCoupon, now))
				.filter(coupon -> status == null || coupon.status() == status)
				.toList();
	}

	/** 지금 진행 중인 쿠폰 중 아직 받을 수 있거나 이미 받은 것. 최근 등록한 것부터 */
	public List<CouponOfferResponse> offers(Long memberId) {
		grantAutomaticCoupons(memberId);
		LocalDateTime now = LocalDateTime.now();
		LocalDate today = now.toLocalDate();
		Set<Long> owned = memberCouponRepository.findCouponIdsByMemberId(memberId);
		boolean business = memberRepository.findById(memberId).map(Member::isApprovedBusiness).orElse(false);
		// 관리자 발급 쿠폰과 회원 유형이 맞지 않는 쿠폰은 받은 것만 보인다(#283).
		return couponRepository.findActive(today).stream()
				.filter(coupon -> owned.contains(coupon.getId())
						|| (coupon.getIssueMethod() != CouponIssueMethod.ADMIN && coupon.allowsMember(business)
								&& coupon.issuableOn(today)))
				.map(coupon -> CouponOfferResponse.of(coupon, owned.contains(coupon.getId()), now))
				.toList();
	}

	/** 받기 버튼(DOWNLOAD) 쿠폰을 받는다. */
	public MyCouponResponse download(Long memberId, Long couponId) {
		Coupon coupon = couponRepository.findById(couponId)
				.filter(found -> found.getIssueMethod() == CouponIssueMethod.DOWNLOAD)
				.orElseThrow(() -> new BusinessException(ErrorCode.COUPON_NOT_FOUND));
		return issue(memberId, coupon);
	}

	/** 쿠폰 코드(CODE)로 쿠폰을 등록한다. 대소문자를 가리지 않는다. */
	public MyCouponResponse redeem(Long memberId, String code) {
		Coupon coupon = couponRepository.findByCode(AdminCouponRequest.normalizeCode(code))
				.filter(found -> found.getIssueMethod() == CouponIssueMethod.CODE)
				.orElseThrow(() -> new BusinessException(ErrorCode.COUPON_CODE_NOT_FOUND));
		return issue(memberId, coupon);
	}

	private MyCouponResponse issue(Long memberId, Coupon coupon) {
		Member member = lockActiveMember(memberId)
				.orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_SUSPENDED));
		if (!coupon.allowsMember(member.isApprovedBusiness())) {
			throw new BusinessException(ErrorCode.COUPON_MEMBER_TARGET_MISMATCH);
		}
		if (memberCouponRepository.existsByMemberIdAndCouponId(memberId, coupon.getId())) {
			throw new BusinessException(ErrorCode.COUPON_ALREADY_ISSUED);
		}
		LocalDateTime now = LocalDateTime.now();
		MemberCoupon issued = tryIssue(memberId, coupon, now);
		if (issued == null) {
			throw new BusinessException(ErrorCode.COUPON_NOT_ISSUABLE);
		}
		return MyCouponResponse.of(issued, now);
	}

	/** 진행 중인 자동 발급 쿠폰 중 아직 받지 않은 것을 발급한다. 발급 수가 다 찬 쿠폰은 건너뛴다. */
	private void grantAutomaticCoupons(Long memberId) {
		LocalDateTime now = LocalDateTime.now();
		List<Coupon> candidates = couponRepository.findActive(CouponIssueMethod.AUTOMATIC, now.toLocalDate());
		if (candidates.isEmpty()) {
			return;
		}
		Set<Long> owned = memberCouponRepository.findCouponIdsByMemberId(memberId);
		List<Coupon> missing = candidates.stream().filter(coupon -> !owned.contains(coupon.getId())).toList();
		Optional<Member> member = missing.isEmpty() ? Optional.empty() : lockActiveMember(memberId);
		if (member.isEmpty()) {
			return;
		}
		boolean business = member.get().isApprovedBusiness();
		// 잠근 뒤 다시 본다. 그사이 같은 회원의 다른 요청이 발급했을 수 있다.
		Set<Long> ownedAfterLock = memberCouponRepository.findCouponIdsByMemberId(memberId);
		for (Coupon coupon : missing) {
			if (!ownedAfterLock.contains(coupon.getId()) && coupon.allowsMember(business)) {
				tryIssue(memberId, coupon, now);
			}
		}
	}

	/** 발급 기간 안이고 발급 수가 남았으면 발급한다. 아니면 null */
	private MemberCoupon tryIssue(Long memberId, Coupon coupon, LocalDateTime now) {
		if (!coupon.issuableOn(now.toLocalDate())) {
			return null;
		}
		// 발급 수 UPDATE가 영속성 컨텍스트를 비우므로 유효기간 계산 등 쿠폰 값이 필요한 일을 먼저 한다.
		MemberCoupon memberCoupon = MemberCoupon.issue(memberId, coupon, now);
		coupon.loadTargets();
		if (couponRepository.increaseIssued(coupon.getId()) == 0) {
			return null;
		}
		return memberCouponRepository.save(memberCoupon);
	}

	/** 회원 행을 잠근다. 정지·탈퇴한 회원이면 빈 값 */
	private Optional<Member> lockActiveMember(Long memberId) {
		return memberRepository.findByIdForUpdate(memberId)
				.filter(member -> member.getStatus() == MemberStatus.ACTIVE);
	}
}
