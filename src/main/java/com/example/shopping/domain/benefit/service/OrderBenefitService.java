package com.example.shopping.domain.benefit.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponPolicy;
import com.example.shopping.domain.benefit.entity.CouponType;
import com.example.shopping.domain.benefit.entity.DiscountPolicy;
import com.example.shopping.domain.benefit.entity.MemberCoupon;
import com.example.shopping.domain.benefit.entity.MemberCouponStatus;
import com.example.shopping.domain.benefit.entity.PointHistory;
import com.example.shopping.domain.benefit.repository.MemberCouponRepository;
import com.example.shopping.domain.benefit.repository.PointHistoryRepository;
import com.example.shopping.domain.member.entity.Member;
import com.example.shopping.domain.member.repository.MemberRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 주문에 쓰는 할인·쿠폰·적립금(#256, #283). 금액 계산은 OrderPricing이 하고, 이 서비스는 쿠폰·설정·회원 정보를 읽어 넘기고
 * 주문을 만들 때 쿠폰과 적립금을 쓴다. 배송비(무료배송 기준 포함)는 할인 전 상품 금액으로 정한다.
 * 결제 전 만료·취소면 쓴 쿠폰과 적립금을 늘 돌려주고, 결제 후 전액 취소·전체 반품이면 쿠폰 설정대로 쿠폰을 돌려준다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class OrderBenefitService {

	/** 쿠폰·적립금을 쓴 주문의 최소 결제 금액(원). 토스페이먼츠 카드 결제의 최소 금액이다. */
	public static final long MIN_PAYMENT_AMOUNT = 100;

	static final String ORDER_USE = "주문 적립금 사용";
	static final String ORDER_RESTORE = "주문 취소·만료로 적립금 복원";
	static final String RETURN_RESTORE = "반품으로 적립금 복원";

	private final MemberCouponRepository memberCouponRepository;
	private final PointHistoryRepository pointHistoryRepository;
	private final MemberRepository memberRepository;
	private final BenefitPolicyService benefitPolicyService;

	/**
	 * 할인·쿠폰·적립금을 이 주문에 쓸 수 있는지 확인하고 금액을 나눈다. 아직 쓰지는 않는다(consume).
	 *
	 * @param lines                 주문 상품(옵션 ID 순)
	 * @param productCouponIds      줄마다(lines와 같은 순서) 쓸 상품 쿠폰(받은 쿠폰 ID). 없으면 null
	 * @param orderCouponId         쓸 주문 쿠폰(받은 쿠폰 ID). 없으면 null
	 * @param pointsToUse           쓸 적립금(원)
	 * @param shippingFee           배송비(원)
	 * @param firstPurchaseEligible 첫 구매 할인을 받을 수 있는 회원인지
	 */
	@Transactional(readOnly = true)
	public OrderPricing.Result quote(Long memberId, List<OrderPricing.Line> lines, List<Long> productCouponIds,
			Long orderCouponId, long pointsToUse, long shippingFee, boolean firstPurchaseEligible, LocalDateTime now) {
		Set<Long> seen = new HashSet<>();
		for (Long id : productCouponIds) {
			if (id != null && !seen.add(id)) {
				throw new BusinessException(ErrorCode.INVALID_INPUT);
			}
		}
		if (orderCouponId != null && !seen.add(orderCouponId)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		boolean business = approvedBusiness(memberId);
		List<OrderPricing.CouponUse> productCoupons = new ArrayList<>();
		for (Long id : productCouponIds) {
			productCoupons.add(id == null ? null : usableCoupon(memberId, id, business, now));
		}
		OrderPricing.CouponUse orderCoupon = orderCouponId == null ? null
				: usableCoupon(memberId, orderCouponId, business, now);
		OrderPricing.Result result = OrderPricing.calculate(new OrderPricing.Input(lines, productCoupons, orderCoupon,
				pointsToUse, shippingFee, benefitPolicyService.discountPolicy(), benefitPolicyService.couponPolicy(),
				business, firstPurchaseEligible, MIN_PAYMENT_AMOUNT));
		if (pointsToUse > balanceOf(memberId)) {
			throw new BusinessException(ErrorCode.POINTS_INSUFFICIENT);
		}
		return result;
	}

	/**
	 * 주문서에서 고를 수 있는 쿠폰(#283). 지금 쓸 수 있는(AVAILABLE) 받은 쿠폰마다 이 주문에 쓸 수 있는지, 어느 옵션에 쓸 수 있는지,
	 * 그 쿠폰 한 장만 쓸 때의 할인 금액을 정한다. 최근에 받은 것부터.
	 *
	 * @param skuIds 줄마다(lines와 같은 순서) 옵션 ID
	 */
	@Transactional(readOnly = true)
	public List<CouponOption> couponOptions(Long memberId, List<OrderPricing.Line> lines, List<Long> skuIds,
			long shippingFee, boolean firstPurchaseEligible, LocalDateTime now) {
		boolean business = approvedBusiness(memberId);
		DiscountPolicy discountPolicy = benefitPolicyService.discountPolicy();
		CouponPolicy couponPolicy = benefitPolicyService.couponPolicy();
		List<CouponOption> options = new ArrayList<>();
		for (MemberCoupon memberCoupon : memberCouponRepository.findByMemberIdOrderByIdDesc(memberId)) {
			if (memberCoupon.statusAt(now) != MemberCouponStatus.AVAILABLE) {
				continue;
			}
			Coupon coupon = memberCoupon.getCoupon();
			OrderPricing.CouponUse use = new OrderPricing.CouponUse(memberCoupon.getId(), coupon);
			if (!coupon.allowsMember(business)) {
				options.add(CouponOption.unavailable(memberCoupon, ErrorCode.COUPON_MEMBER_TARGET_MISMATCH));
				continue;
			}
			List<Integer> targets = new ArrayList<>();
			long targetAmount = 0;
			for (int i = 0; i < lines.size(); i++) {
				OrderPricing.Line line = lines.get(i);
				if (coupon.appliesTo(line.productId(), line.categoryChain())) {
					targets.add(i);
					targetAmount += line.amount();
				}
			}
			if (targets.isEmpty()) {
				options.add(CouponOption.unavailable(memberCoupon, ErrorCode.COUPON_TARGET_MISMATCH));
				continue;
			}
			List<Integer> usable = coupon.getCouponType() == CouponType.PRODUCT
					? targets.stream().filter(i -> lines.get(i).amount() >= coupon.getMinimumOrderAmount()).toList()
					: targetAmount >= coupon.getMinimumOrderAmount() ? targets : List.of();
			if (usable.isEmpty()) {
				options.add(CouponOption.unavailable(memberCoupon, ErrorCode.COUPON_MINIMUM_ORDER_NOT_MET));
				continue;
			}
			long expected = 0;
			if (coupon.getCouponType() == CouponType.ORDER) {
				expected = OrderPricing.calculate(new OrderPricing.Input(lines, null, use, 0, shippingFee,
						discountPolicy, couponPolicy, business, firstPurchaseEligible, MIN_PAYMENT_AMOUNT))
						.couponDiscount();
			} else {
				for (int index : usable) {
					List<OrderPricing.CouponUse> productCoupons = new ArrayList<>(Collections.nCopies(lines.size(),
							(OrderPricing.CouponUse) null));
					productCoupons.set(index, use);
					expected = Math.max(expected, OrderPricing.calculate(new OrderPricing.Input(lines,
							productCoupons, null, 0, shippingFee, discountPolicy, couponPolicy, business,
							firstPurchaseEligible, MIN_PAYMENT_AMOUNT)).couponDiscount());
				}
			}
			options.add(new CouponOption(memberCoupon, true, null, usable.stream().map(skuIds::get).toList(),
					expected));
		}
		return options;
	}

	/**
	 * 저장한 주문에 쿠폰과 적립금을 쓴다. 그사이 다른 주문이 같은 쿠폰이나 적립금을 먼저 썼으면 예외를 던져 주문 전체를 되돌린다.
	 * 조건부 UPDATE라 영속성 컨텍스트가 비워진다(주문 엔티티를 더 고치려면 다시 읽는다).
	 */
	public void consume(Long memberId, Long orderId, OrderPricing.Result result, LocalDateTime now) {
		for (Long memberCouponId : result.memberCouponIds()) {
			if (memberCouponRepository.use(memberCouponId, memberId, orderId, now) == 0) {
				throw new BusinessException(ErrorCode.COUPON_NOT_APPLICABLE);
			}
		}
		long points = result.points();
		if (points > 0) {
			if (pointHistoryRepository.changeBalance(memberId, -points) == 0) {
				throw new BusinessException(ErrorCode.POINTS_INSUFFICIENT);
			}
			pointHistoryRepository.save(PointHistory.forOrder(memberId, -points, ORDER_USE, orderId, now));
		}
	}

	/**
	 * 주문에 쓴 적립금과(restoreCoupons이면) 쿠폰을 돌려준다. 주문이 끝나 재고를 되돌리는 곳(OrderTxService)에서 함께 부르며,
	 * 그 경로는 상태 전이(만료·취소는 끝 상태라 되돌아오지 않는다)로 주문마다 한 번만 실행된다.
	 *
	 * @param paid 결제한 주문을 취소했는지. 결제 전에 끝난 주문은 쿠폰을 늘 돌려주고, 결제한 주문은 쿠폰 설정(restoreOnCancel)대로 한다
	 */
	public void restore(Long orderId, Long memberId, long pointsUsed, boolean paid) {
		if (!paid || benefitPolicyService.couponPolicy().isRestoreOnCancel()) {
			memberCouponRepository.restoreByOrderId(orderId);
		}
		if (pointsUsed > 0) {
			pointHistoryRepository.changeBalance(memberId, pointsUsed);
			pointHistoryRepository.save(
					PointHistory.forOrder(memberId, pointsUsed, ORDER_RESTORE, orderId, LocalDateTime.now()));
		}
	}

	/**
	 * 반품한 상품에 붙은 적립금 몫을 돌려준다(#258). 반품 완료(주문마다 신청 하나씩, 조건부 UPDATE로 한 번만)에서 부른다.
	 * 조건부 UPDATE라 영속성 컨텍스트가 비워진다.
	 */
	public void returnPoints(Long memberId, Long orderId, long points, LocalDateTime now) {
		if (points <= 0) {
			return;
		}
		pointHistoryRepository.changeBalance(memberId, points);
		pointHistoryRepository.save(PointHistory.forOrder(memberId, points, RETURN_RESTORE, orderId, now));
	}

	/**
	 * 주문 상품을 모두 반품했을 때 그 주문에 쓴 쿠폰을 되돌린다(#258). 쿠폰 설정(restoreOnFullReturn)이 꺼져 있거나 쿠폰을 쓰지 않았으면
	 * 아무것도 하지 않는다.
	 */
	public void restoreCoupon(Long orderId) {
		if (benefitPolicyService.couponPolicy().isRestoreOnFullReturn()) {
			memberCouponRepository.restoreByOrderId(orderId);
		}
	}

	@Transactional(readOnly = true)
	public long balanceOf(Long memberId) {
		return Optional.ofNullable(pointHistoryRepository.findBalance(memberId)).orElse(0L);
	}

	/** 쿠폰을 쓴 주문에 적립금도 쓸 수 있는지(쿠폰 설정) */
	@Transactional(readOnly = true)
	public boolean couponWithPointsAllowed() {
		return benefitPolicyService.couponPolicy().isAllowCouponWithPoints();
	}

	/** 상품 쿠폰과 주문 쿠폰을 함께 쓸 수 있는지(쿠폰 설정) */
	@Transactional(readOnly = true)
	public boolean productAndOrderCouponAllowed() {
		return benefitPolicyService.couponPolicy().isAllowProductAndOrderCoupon();
	}

	/** 주문 상품을 모두 반품하면 쓴 쿠폰을 돌려주는지(쿠폰 설정) */
	@Transactional(readOnly = true)
	public boolean couponRestoredOnFullReturn() {
		return benefitPolicyService.couponPolicy().isRestoreOnFullReturn();
	}

	/** 첫 구매 할인이 켜져 있는지(할인 설정) */
	@Transactional(readOnly = true)
	public boolean firstPurchaseEnabled() {
		return benefitPolicyService.discountPolicy().isFirstPurchaseEnabled();
	}

	private boolean approvedBusiness(Long memberId) {
		return memberRepository.findById(memberId).map(Member::isApprovedBusiness).orElse(false);
	}

	/** 내 쿠폰이고 지금 쓸 수 있고 회원 유형이 맞는지 확인한다. */
	private OrderPricing.CouponUse usableCoupon(Long memberId, Long memberCouponId, boolean business,
			LocalDateTime now) {
		MemberCoupon memberCoupon = memberCouponRepository.findByIdAndMemberId(memberCouponId, memberId)
				.orElseThrow(() -> new BusinessException(ErrorCode.COUPON_NOT_FOUND));
		if (memberCoupon.statusAt(now) != MemberCouponStatus.AVAILABLE) {
			throw new BusinessException(ErrorCode.COUPON_NOT_APPLICABLE);
		}
		Coupon coupon = memberCoupon.getCoupon();
		if (!coupon.allowsMember(business)) {
			throw new BusinessException(ErrorCode.COUPON_MEMBER_TARGET_MISMATCH);
		}
		coupon.loadTargets();
		return new OrderPricing.CouponUse(memberCouponId, coupon);
	}

	/**
	 * 주문서에서 고를 수 있는 쿠폰 하나
	 *
	 * @param memberCoupon           받은 쿠폰
	 * @param applicable             이 주문에 쓸 수 있는지
	 * @param unavailableReason      쓸 수 없는 까닭(오류 코드). 쓸 수 있으면 null
	 * @param applicableSkuIds       쓸 수 있는 옵션 ID. 상품 쿠폰은 이 옵션 중 하나에, 주문 쿠폰은 이 옵션들의 합계에 적용한다
	 * @param expectedDiscountAmount 이 쿠폰 한 장만 쓸 때의 할인(원). 상품 쿠폰은 가장 많이 깎이는 옵션 기준
	 */
	public record CouponOption(MemberCoupon memberCoupon, boolean applicable, ErrorCode unavailableReason,
			List<Long> applicableSkuIds, long expectedDiscountAmount) {

		static CouponOption unavailable(MemberCoupon memberCoupon, ErrorCode reason) {
			return new CouponOption(memberCoupon, false, reason, List.of(), 0);
		}
	}
}
