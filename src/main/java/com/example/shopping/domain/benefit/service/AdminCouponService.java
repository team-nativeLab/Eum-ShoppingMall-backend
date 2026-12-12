package com.example.shopping.domain.benefit.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.benefit.dto.request.AdminCouponIssueRequest;
import com.example.shopping.domain.benefit.dto.request.AdminCouponRequest;
import com.example.shopping.domain.benefit.dto.response.AdminCouponIssueResponse;
import com.example.shopping.domain.benefit.dto.response.AdminCouponResponse;
import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponBenefitType;
import com.example.shopping.domain.benefit.entity.CouponIssueSkipReason;
import com.example.shopping.domain.benefit.entity.CouponTargetType;
import com.example.shopping.domain.benefit.entity.MemberCoupon;
import com.example.shopping.domain.benefit.entity.CouponValidityMode;
import com.example.shopping.domain.benefit.repository.CouponRepository;
import com.example.shopping.domain.benefit.repository.MemberCouponRepository;
import com.example.shopping.domain.member.entity.Member;
import com.example.shopping.domain.member.entity.MemberStatus;
import com.example.shopping.domain.member.repository.MemberRepository;
import com.example.shopping.domain.product.repository.CategoryRepository;
import com.example.shopping.domain.product.repository.ProductRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.PageResponse;

import lombok.RequiredArgsConstructor;

/** 관리자 쿠폰 등록·수정·삭제(#256) */
@Service
@RequiredArgsConstructor
@Transactional
public class AdminCouponService {

	private static final int MAX_RATE = 100;

	private final CouponRepository couponRepository;
	private final MemberCouponRepository memberCouponRepository;
	private final MemberRepository memberRepository;
	private final ProductRepository productRepository;
	private final CategoryRepository categoryRepository;

	/** 최근 등록한 것부터 */
	@Transactional(readOnly = true)
	public PageResponse<AdminCouponResponse> list(Pageable pageable) {
		Page<Coupon> page = couponRepository
				.findAllByOrderByIdDesc(PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
		Map<Long, Long> usedCounts = usedCounts(page.getContent().stream().map(Coupon::getId).toList());
		LocalDate today = LocalDate.now();
		return PageResponse.from(page.map(coupon -> AdminCouponResponse.of(coupon,
				usedCounts.getOrDefault(coupon.getId(), 0L), today)));
	}

	public AdminCouponResponse create(AdminCouponRequest request) {
		Coupon.Fields fields = validate(request);
		if (couponRepository.existsByCode(fields.code())) {
			throw new BusinessException(ErrorCode.COUPON_CODE_DUPLICATED);
		}
		Coupon coupon = couponRepository.saveAndFlush(Coupon.create(fields));
		return AdminCouponResponse.of(coupon, 0, LocalDate.now());
	}

	/** 전체 수정. 할인 값·최소 주문 금액·중지는 이미 받은 쿠폰에도 적용하고, 이미 받은 쿠폰의 유효기간은 그대로다. */
	public AdminCouponResponse update(Long couponId, AdminCouponRequest request) {
		Coupon coupon = find(couponId);
		Coupon.Fields fields = validate(request);
		if (couponRepository.existsByCodeAndIdNot(fields.code(), couponId)) {
			throw new BusinessException(ErrorCode.COUPON_CODE_DUPLICATED);
		}
		coupon.change(fields);
		couponRepository.flush();
		return AdminCouponResponse.of(coupon, usedCounts(List.of(couponId)).getOrDefault(couponId, 0L),
				LocalDate.now());
	}

	/** 한 장도 발급하지 않은 쿠폰만 지운다. 발급한 쿠폰은 중지(paused)로 바꾼다. */
	public void delete(Long couponId) {
		Coupon coupon = find(couponId);
		if (coupon.getIssuedCount() > 0 || memberCouponRepository.existsByCouponId(couponId)) {
			throw new BusinessException(ErrorCode.COUPON_IN_USE);
		}
		couponRepository.delete(coupon);
	}

	/**
	 * 관리자가 고른 회원에게 쿠폰을 발급한다(#283). 받는 방법과 상관없이 발급할 수 있고, 진행 중이 아니면 409(COUPON_NOT_ISSUABLE)다.
	 * 이미 받았거나 정지·탈퇴했거나 회원 유형이 맞지 않는 회원, 발급 수량이 다 찬 뒤의 회원은 건너뛰고 까닭을 돌려준다.
	 * 회원 행을 ID 순서대로 먼저 잠그고 발급 수를 늘린다(회원 쿠폰 받기와 같은 순서).
	 */
	public AdminCouponIssueResponse issue(Long couponId, AdminCouponIssueRequest request) {
		Coupon coupon = find(couponId);
		LocalDateTime now = LocalDateTime.now();
		if (!coupon.issuableOn(now.toLocalDate())) {
			throw new BusinessException(ErrorCode.COUPON_NOT_ISSUABLE);
		}
		// 발급 수 UPDATE가 영속성 컨텍스트를 비우므로 쿠폰·회원 값이 필요한 일을 먼저 한다.
		coupon.loadTargets();
		Set<Long> memberIds = new LinkedHashSet<>(request.memberIds());
		Map<Long, Member> members = memberRepository.findAllByIdInForUpdate(memberIds).stream()
				.collect(Collectors.toMap(Member::getId, Function.identity()));
		Set<Long> owned = memberCouponRepository.findMemberIdsByCouponIdAndMemberIdIn(couponId, memberIds);
		List<AdminCouponIssueResponse.Skipped> skipped = new ArrayList<>();
		List<Long> targets = new ArrayList<>();
		for (Long memberId : memberIds) {
			Member member = members.get(memberId);
			CouponIssueSkipReason reason = member == null ? CouponIssueSkipReason.MEMBER_NOT_FOUND
					: member.getStatus() != MemberStatus.ACTIVE ? CouponIssueSkipReason.MEMBER_NOT_ACTIVE
					: owned.contains(memberId) ? CouponIssueSkipReason.ALREADY_ISSUED
					: !coupon.allowsMember(member.isApprovedBusiness()) ? CouponIssueSkipReason.MEMBER_TARGET_MISMATCH
					: null;
			if (reason == null) {
				targets.add(memberId);
			} else {
				skipped.add(new AdminCouponIssueResponse.Skipped(memberId, reason));
			}
		}
		int issued = 0;
		for (Long memberId : targets) {
			MemberCoupon memberCoupon = MemberCoupon.issue(memberId, coupon, now);
			if (couponRepository.increaseIssued(couponId) == 0) {
				skipped.add(new AdminCouponIssueResponse.Skipped(memberId, CouponIssueSkipReason.LIMIT_REACHED));
				continue;
			}
			memberCouponRepository.save(memberCoupon);
			issued++;
		}
		memberCouponRepository.flush();
		return new AdminCouponIssueResponse(issued, skipped);
	}

	private Coupon find(Long couponId) {
		return couponRepository.findById(couponId)
				.orElseThrow(() -> new BusinessException(ErrorCode.COUPON_NOT_FOUND));
	}

	private Coupon.Fields validate(AdminCouponRequest request) {
		if (request.endsAt().isBefore(request.startsAt())) {
			throw new BusinessException(ErrorCode.COUPON_INVALID_PERIOD);
		}
		if (request.benefitType() == CouponBenefitType.RATE && request.benefitValue() > MAX_RATE) {
			throw new BusinessException(ErrorCode.COUPON_INVALID_RATE);
		}
		if (request.validityMode() == CouponValidityMode.ISSUE_DAYS && request.validityDays() == null) {
			throw new BusinessException(ErrorCode.COUPON_VALIDITY_DAYS_REQUIRED);
		}
		Coupon.Fields fields = request.toFields();
		if (fields.targetType() == CouponTargetType.PRODUCTS) {
			if (fields.productIds().isEmpty()) {
				throw new BusinessException(ErrorCode.COUPON_TARGET_REQUIRED);
			}
			if (productRepository.findAllById(fields.productIds()).size() != fields.productIds().size()) {
				throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND);
			}
		} else if (fields.targetType() == CouponTargetType.CATEGORIES) {
			if (fields.categoryIds().isEmpty()) {
				throw new BusinessException(ErrorCode.COUPON_TARGET_REQUIRED);
			}
			if (categoryRepository.findAllById(fields.categoryIds()).size() != fields.categoryIds().size()) {
				throw new BusinessException(ErrorCode.CATEGORY_NOT_FOUND);
			}
		}
		return fields;
	}

	private Map<Long, Long> usedCounts(Collection<Long> couponIds) {
		if (couponIds.isEmpty()) {
			return Map.of();
		}
		return memberCouponRepository.countUsedByCouponIds(couponIds).stream()
				.collect(Collectors.toMap(row -> (Long) row[0], row -> (Long) row[1]));
	}
}
