package com.example.shopping.domain.benefit.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.benefit.dto.request.AdminCouponRequest;
import com.example.shopping.domain.benefit.dto.response.AdminCouponResponse;
import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponBenefitType;
import com.example.shopping.domain.benefit.entity.CouponValidityMode;
import com.example.shopping.domain.benefit.repository.CouponRepository;
import com.example.shopping.domain.benefit.repository.MemberCouponRepository;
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
		return request.toFields();
	}

	private Map<Long, Long> usedCounts(Collection<Long> couponIds) {
		if (couponIds.isEmpty()) {
			return Map.of();
		}
		return memberCouponRepository.countUsedByCouponIds(couponIds).stream()
				.collect(Collectors.toMap(row -> (Long) row[0], row -> (Long) row[1]));
	}
}
