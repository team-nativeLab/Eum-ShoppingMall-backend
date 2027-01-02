package com.example.shopping.domain.member.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.example.shopping.domain.member.dto.response.AdminMemberDetailResponse;
import com.example.shopping.domain.member.dto.response.AdminMemberSummaryResponse;
import com.example.shopping.domain.member.entity.BusinessStatus;
import com.example.shopping.domain.member.entity.Member;
import com.example.shopping.domain.member.entity.MemberRole;
import com.example.shopping.domain.member.entity.MemberStatus;
import com.example.shopping.domain.member.dto.request.AdminBusinessReviewRequest;
import com.example.shopping.domain.member.dto.request.AdminMemberStatusUpdateRequest;
import com.example.shopping.domain.member.repository.MemberRepository;
import com.example.shopping.domain.order.entity.Order;
import com.example.shopping.domain.order.repository.OrderRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.persistence.LikePatterns;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.validation.SortValidator;
import com.example.shopping.global.security.MemberTokenStateCache;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminMemberService {

	private static final int RECENT_ORDER_COUNT = 20;
	private static final Set<String> SORTABLE = Set.of("id", "email", "name", "createdAt");

	private final MemberRepository memberRepository;
	private final OrderRepository orderRepository;
	private final RefreshTokenService refreshTokenService;
	private final MemberTokenStateCache memberTokenStateCache;

	public PageResponse<AdminMemberSummaryResponse> search(String keyword, MemberStatus status,
			BusinessStatus businessStatus, Pageable pageable) {
		SortValidator.requireAllowed(pageable, SORTABLE);
		String trimmed = StringUtils.hasText(keyword) ? keyword.trim() : null;
		String emailPattern = trimmed == null ? null : LikePatterns.contains(trimmed.toLowerCase(Locale.ROOT));
		String namePattern = trimmed == null ? null : LikePatterns.contains(trimmed);
		return PageResponse.from(memberRepository
				.search(status, businessStatus, emailPattern, namePattern, memberId(trimmed), pageable)
				.map(AdminMemberSummaryResponse::from));
	}

	/** 숫자로만 된 검색어는 회원 ID로도 찾는다. 회원 ID 범위를 넘는 긴 숫자는 이메일·이름에서만 찾는다. */
	private static Long memberId(String keyword) {
		return keyword != null && keyword.matches("[0-9]{1,18}") ? Long.valueOf(keyword) : null;
	}

	public AdminMemberDetailResponse getDetail(Long memberId) {
		Member member = memberRepository.findById(memberId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
		List<Order> recentOrders = orderRepository.findByMemberId(memberId,
				PageRequest.of(0, RECENT_ORDER_COUNT, Sort.by(Sort.Direction.DESC, "createdAt"))).getContent();
		return AdminMemberDetailResponse.of(member, recentOrders);
	}

	/**
	 * 사업자 회원 승인·반려(#283). 자기 자신은 심사하지 않는다. 적립금처럼 다른 요청이 바꾸는 칸을 덮어쓰지 않도록 회원 행을 잠그고 바꾼다.
	 */
	@Transactional
	public AdminMemberDetailResponse reviewBusiness(Long actorId, Long targetId, AdminBusinessReviewRequest request) {
		if (actorId.equals(targetId)) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		BusinessStatus status = BusinessStatus.valueOf(request.status());
		String reason = StringUtils.hasText(request.reason()) ? request.reason().trim() : null;
		if (status == BusinessStatus.REJECTED && reason == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		Member target = memberRepository.findByIdForUpdate(targetId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
		if (target.getBusinessStatus() == null) {
			throw new BusinessException(ErrorCode.BUSINESS_PROFILE_NOT_FOUND);
		}
		target.reviewBusiness(status, reason, LocalDateTime.now());
		List<Order> recentOrders = orderRepository.findByMemberId(targetId,
				PageRequest.of(0, RECENT_ORDER_COUNT, Sort.by(Sort.Direction.DESC, "createdAt"))).getContent();
		return AdminMemberDetailResponse.of(target, recentOrders);
	}

	@Transactional
	public AdminMemberDetailResponse changeRole(Long actorId, Long targetId, String requestedRole) {
		Member actor = memberRepository.findById(actorId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
		if (actor.getRole() != MemberRole.SUPER_ADMIN) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		if (actorId.equals(targetId)) {
			// 자기 권한 변경은 잘못된 요청(400)이다. 권한이 없는 것과 구분해 화면이 안내 문구를 고르게 한다.
			throw new BusinessException(ErrorCode.SELF_ROLE_CHANGE_NOT_ALLOWED);
		}
		Member target = memberRepository.findById(targetId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
		if (target.getRole() == MemberRole.SUPER_ADMIN) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		if (target.getStatus() == MemberStatus.WITHDRAWN) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		MemberRole role = MemberRole.valueOf(requestedRole);
		if (role == MemberRole.ADMIN && target.getStatus() != MemberStatus.ACTIVE) {
			throw new BusinessException(ErrorCode.ACCOUNT_SUSPENDED);
		}
		if (target.getRole() != role) {
			target.changeRole(role);
			refreshTokenService.revokeAll(targetId);
			memberTokenStateCache.refresh(target);
		}
		List<Order> recentOrders = orderRepository.findByMemberId(targetId,
				PageRequest.of(0, RECENT_ORDER_COUNT, Sort.by(Sort.Direction.DESC, "createdAt"))).getContent();
		return AdminMemberDetailResponse.of(target, recentOrders);
	}

	@Transactional
	public AdminMemberDetailResponse changeStatus(Long actorId, Long targetId, AdminMemberStatusUpdateRequest request) {
		Member actor = memberRepository.findById(actorId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
		if (actor.getRole() != MemberRole.ADMIN && actor.getRole() != MemberRole.SUPER_ADMIN) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		if (actorId.equals(targetId)) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		Member target = memberRepository.findById(targetId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
		if (target.getRole() == MemberRole.SUPER_ADMIN || target.getStatus() == MemberStatus.WITHDRAWN) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
		MemberStatus status = MemberStatus.valueOf(request.status());
		if (status == MemberStatus.SUSPENDED && !StringUtils.hasText(request.reason())) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		if (target.getStatus() != status) {
			target.changeStatus(status, request.reason() == null ? null : request.reason().trim());
			memberTokenStateCache.refresh(target);
			if (status == MemberStatus.SUSPENDED) {
				refreshTokenService.revokeAll(targetId);
			}
		}
		List<Order> recentOrders = orderRepository.findByMemberId(targetId,
				PageRequest.of(0, RECENT_ORDER_COUNT, Sort.by(Sort.Direction.DESC, "createdAt"))).getContent();
		return AdminMemberDetailResponse.of(target, recentOrders);
	}
}
