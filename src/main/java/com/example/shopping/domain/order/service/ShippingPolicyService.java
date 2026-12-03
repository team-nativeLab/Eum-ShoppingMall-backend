package com.example.shopping.domain.order.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.order.dto.request.ShippingPolicyRequest;
import com.example.shopping.domain.order.dto.response.RemoteAreaFeeResponse;
import com.example.shopping.domain.order.dto.response.ShippingPolicyResponse;
import com.example.shopping.domain.order.entity.ShippingPolicy;
import com.example.shopping.domain.order.repository.ShippingPolicyRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ShippingPolicyService {

	private final ShippingPolicyRepository shippingPolicyRepository;

	/** 지금 적용하는 배송비 정책. 관리자가 아직 정하지 않았으면 기본값 */
	public ShippingPolicy current() {
		return shippingPolicyRepository.findById(ShippingPolicy.ID).orElseGet(ShippingPolicy::defaults);
	}

	/** 우편번호의 추가 배송비 지역과 금액(#254). 다섯 자리 숫자가 아니면 400 */
	public RemoteAreaFeeResponse remoteAreaFee(String zipCode) {
		if (zipCode == null || !zipCode.trim().matches("\\d{5}")) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		ShippingPolicy policy = current();
		String zip = zipCode.trim();
		return new RemoteAreaFeeResponse(zip, policy.remoteAreaOf(zip), policy.remoteAreaFeeFor(zip));
	}

	public ShippingPolicyResponse get() {
		return ShippingPolicyResponse.from(current());
	}

	/** 이후 장바구니 금액과 새 주문에 적용한다. 이미 만든 주문의 금액은 바뀌지 않는다. */
	@Transactional
	public ShippingPolicyResponse update(ShippingPolicyRequest request) {
		ShippingPolicy policy = current();
		policy.change(request.shippingFee(), request.freeShippingThreshold());
		policy.changeExtraFees(request.remoteAreaFeeEnabled(), request.jejuExtraFee(), request.islandExtraFee(),
				request.islandZipRanges(), request.returnShippingFee(), request.exchangeShippingFee(),
				request.combineReturnShipping());
		return ShippingPolicyResponse.from(shippingPolicyRepository.saveAndFlush(policy));
	}
}
