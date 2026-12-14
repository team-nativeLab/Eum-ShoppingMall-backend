package com.example.shopping.domain.benefit.service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.benefit.dto.request.CouponPolicyRequest;
import com.example.shopping.domain.benefit.dto.request.DiscountPolicyRequest;
import com.example.shopping.domain.benefit.dto.response.BenefitPolicyResponse;
import com.example.shopping.domain.benefit.dto.response.CouponPolicyResponse;
import com.example.shopping.domain.benefit.dto.response.DiscountPolicyResponse;
import com.example.shopping.domain.benefit.entity.BusinessDiscountScope;
import com.example.shopping.domain.benefit.entity.CouponBenefitType;
import com.example.shopping.domain.benefit.entity.CouponPolicy;
import com.example.shopping.domain.benefit.entity.DiscountPolicy;
import com.example.shopping.domain.benefit.repository.CouponPolicyRepository;
import com.example.shopping.domain.benefit.repository.DiscountPolicyRepository;
import com.example.shopping.domain.product.repository.CategoryRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/** 쿠폰 사용 설정과 쇼핑몰 공통 할인 설정(#283). 둘 다 한 행이며 저장하기 전에는 기본값이다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BenefitPolicyService {

	private static final int MAX_RATE = 100;

	private final CouponPolicyRepository couponPolicyRepository;
	private final DiscountPolicyRepository discountPolicyRepository;
	private final CategoryRepository categoryRepository;

	/** 지금 적용하는 쿠폰 사용 설정. 저장하기 전에는 모두 허용 */
	public CouponPolicy couponPolicy() {
		return couponPolicyRepository.findById(CouponPolicy.ID).orElseGet(CouponPolicy::defaults);
	}

	/** 지금 적용하는 할인 설정. 저장하기 전에는 모두 꺼져 있다 */
	public DiscountPolicy discountPolicy() {
		return discountPolicyRepository.findById(DiscountPolicy.ID).orElseGet(DiscountPolicy::defaults);
	}

	public CouponPolicyResponse getCouponPolicy() {
		return CouponPolicyResponse.from(couponPolicy());
	}

	public DiscountPolicyResponse getDiscountPolicy() {
		return DiscountPolicyResponse.from(discountPolicy());
	}

	public BenefitPolicyResponse getBenefitPolicy() {
		return BenefitPolicyResponse.of(getDiscountPolicy(), getCouponPolicy());
	}

	@Transactional
	public CouponPolicyResponse updateCouponPolicy(CouponPolicyRequest request) {
		CouponPolicy policy = couponPolicy();
		policy.change(request.allowProductAndOrderCoupon(), request.allowCouponWithPoints(),
				request.restoreOnCancel(), request.restoreOnFullReturn());
		return CouponPolicyResponse.from(couponPolicyRepository.saveAndFlush(policy));
	}

	@Transactional
	public DiscountPolicyResponse updateDiscountPolicy(DiscountPolicyRequest request) {
		DiscountPolicyRequest.Business business = request.business();
		DiscountPolicyRequest.FirstPurchase first = request.firstPurchase();
		Set<Long> categoryIds = business.categoryIds() == null ? Set.of() : new LinkedHashSet<>(business.categoryIds());
		if (business.enabled() && business.rate() < 1) {
			throw new BusinessException(ErrorCode.DISCOUNT_POLICY_INVALID);
		}
		if (business.scope() == BusinessDiscountScope.CATEGORIES) {
			if (categoryIds.isEmpty()) {
				throw new BusinessException(ErrorCode.DISCOUNT_POLICY_INVALID);
			}
			if (categoryRepository.findAllById(categoryIds).size() != categoryIds.size()) {
				throw new BusinessException(ErrorCode.CATEGORY_NOT_FOUND);
			}
		}
		if (first.enabled() && first.benefitValue() < 1) {
			throw new BusinessException(ErrorCode.DISCOUNT_POLICY_INVALID);
		}
		if (first.benefitType() == CouponBenefitType.RATE && first.benefitValue() > MAX_RATE) {
			throw new BusinessException(ErrorCode.COUPON_INVALID_RATE);
		}
		DiscountPolicy policy = discountPolicy();
		policy.changeBusiness(business.enabled(), business.rate(), business.scope(), List.copyOf(categoryIds),
				business.couponStacking());
		policy.changeFirstPurchase(first.enabled(), first.benefitType(), first.benefitValue(),
				first.maxDiscountAmount(), first.minimumOrderAmount(), first.couponStacking());
		return DiscountPolicyResponse.from(discountPolicyRepository.saveAndFlush(policy));
	}
}
