package com.example.shopping.domain.benefit.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.example.shopping.domain.benefit.dto.request.AdminPointRequest;
import com.example.shopping.domain.benefit.dto.response.AdminPointResponse;
import com.example.shopping.domain.benefit.dto.response.MyPointsResponse;
import com.example.shopping.domain.benefit.dto.response.PointHistoryResponse;
import com.example.shopping.domain.benefit.entity.PointHistory;
import com.example.shopping.domain.benefit.repository.PointHistoryRepository;
import com.example.shopping.domain.member.entity.MemberStatus;
import com.example.shopping.domain.member.repository.MemberRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.PageResponse;

import lombok.RequiredArgsConstructor;

/**
 * 적립금(#256). 잔액(member.point_balance)과 증감 내역(point_history)을 같은 트랜잭션에서 함께 바꾼다.
 * 지금은 관리자 지급·차감과 주문 사용·복원만 있고, 구매 적립과 자동 소멸은 없다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PointService {

	private final PointHistoryRepository pointHistoryRepository;
	private final MemberRepository memberRepository;

	@Transactional(readOnly = true)
	public MyPointsResponse myPoints(Long memberId, Pageable pageable) {
		long balance = Optional.ofNullable(pointHistoryRepository.findBalance(memberId)).orElse(0L);
		Page<PointHistoryResponse> history = pointHistoryRepository
				.findByMemberIdOrderByIdDesc(memberId, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()))
				.map(PointHistoryResponse::from);
		return new MyPointsResponse(balance, PageResponse.from(history));
	}

	/** 관리자 적립금 내역. memberId가 null이면 모든 회원 */
	@Transactional(readOnly = true)
	public PageResponse<AdminPointResponse> adminHistory(Long memberId, Pageable pageable) {
		PageRequest page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
		Page<PointHistory> history = memberId == null ? pointHistoryRepository.findAllByOrderByIdDesc(page)
				: pointHistoryRepository.findByMemberIdOrderByIdDesc(memberId, page);
		return PageResponse.from(history.map(AdminPointResponse::from));
	}

	/** 관리자 지급(양수)·차감(음수). 탈퇴한 회원에게는 하지 않는다. */
	public AdminPointResponse adjust(Long adminId, AdminPointRequest request) {
		long amount = request.amount();
		if (amount == 0) {
			throw new BusinessException(ErrorCode.POINTS_ZERO_AMOUNT);
		}
		Long memberId = request.memberId();
		memberRepository.findById(memberId)
				.filter(member -> member.getStatus() != MemberStatus.WITHDRAWN)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
		if (pointHistoryRepository.changeBalance(memberId, amount) == 0) {
			throw new BusinessException(ErrorCode.POINTS_INSUFFICIENT);
		}
		String description = StringUtils.hasText(request.description()) ? request.description().strip()
				: amount > 0 ? "관리자 지급" : "관리자 차감";
		PointHistory history = pointHistoryRepository.save(PointHistory.byAdmin(memberId, amount, description,
				request.reason().strip(), adminId, request.expiresAt(), LocalDateTime.now()));
		return AdminPointResponse.from(history);
	}
}
