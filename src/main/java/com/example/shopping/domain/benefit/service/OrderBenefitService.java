package com.example.shopping.domain.benefit.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.MemberCoupon;
import com.example.shopping.domain.benefit.entity.MemberCouponStatus;
import com.example.shopping.domain.benefit.entity.PointHistory;
import com.example.shopping.domain.benefit.repository.MemberCouponRepository;
import com.example.shopping.domain.benefit.repository.PointHistoryRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 주문에 쓰는 쿠폰·적립금(#256). 주문 한 건에 쿠폰은 한 장, 적립금은 쿠폰 할인 후 상품 금액까지 쓴다.
 * 쿠폰 할인은 상품 금액에 적용하고, 무료배송 기준과 배송비는 할인 전 상품 금액으로 정한다.
 * 결제 전 만료·취소, 결제 후 전액 취소로 주문이 끝나면 쓴 쿠폰과 적립금을 돌려준다.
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

	/**
	 * 쿠폰과 적립금을 이 주문에 쓸 수 있는지 확인하고 할인 금액을 정한다. 아직 쓰지는 않는다(consume).
	 *
	 * @param memberCouponId 쓸 쿠폰(받은 쿠폰 ID). 없으면 null
	 * @param pointsToUse    쓸 적립금(원)
	 * @param itemAmount     상품 금액 합계(원)
	 */
	@Transactional(readOnly = true)
	public Benefits quote(Long memberId, Long memberCouponId, long pointsToUse, long itemAmount, LocalDateTime now) {
		long discount = 0;
		if (memberCouponId != null) {
			MemberCoupon memberCoupon = memberCouponRepository.findByIdAndMemberId(memberCouponId, memberId)
					.orElseThrow(() -> new BusinessException(ErrorCode.COUPON_NOT_FOUND));
			if (memberCoupon.statusAt(now) != MemberCouponStatus.AVAILABLE) {
				throw new BusinessException(ErrorCode.COUPON_NOT_APPLICABLE);
			}
			Coupon coupon = memberCoupon.getCoupon();
			if (itemAmount < coupon.getMinimumOrderAmount()) {
				throw new BusinessException(ErrorCode.COUPON_MINIMUM_ORDER_NOT_MET);
			}
			discount = coupon.discountFor(itemAmount);
		}
		if (pointsToUse < 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		if (pointsToUse > itemAmount - discount) {
			throw new BusinessException(ErrorCode.POINTS_EXCEED_ORDER);
		}
		if (pointsToUse > balanceOf(memberId)) {
			throw new BusinessException(ErrorCode.POINTS_INSUFFICIENT);
		}
		return new Benefits(memberCouponId, discount, pointsToUse);
	}

	/**
	 * 저장한 주문에 쿠폰과 적립금을 쓴다. 그사이 다른 주문이 같은 쿠폰이나 적립금을 먼저 썼으면 예외를 던져 주문 전체를 되돌린다.
	 * 조건부 UPDATE라 영속성 컨텍스트가 비워진다(주문 엔티티를 더 고치려면 다시 읽는다).
	 */
	public void consume(Long memberId, Long orderId, Benefits benefits, LocalDateTime now) {
		if (benefits.memberCouponId() != null
				&& memberCouponRepository.use(benefits.memberCouponId(), memberId, orderId, now) == 0) {
			throw new BusinessException(ErrorCode.COUPON_NOT_APPLICABLE);
		}
		if (benefits.points() > 0) {
			if (pointHistoryRepository.changeBalance(memberId, -benefits.points()) == 0) {
				throw new BusinessException(ErrorCode.POINTS_INSUFFICIENT);
			}
			pointHistoryRepository.save(PointHistory.forOrder(memberId, -benefits.points(), ORDER_USE, orderId, now));
		}
	}

	/**
	 * 주문에 쓴 쿠폰과 적립금을 돌려준다. 주문이 끝나 재고를 되돌리는 곳(OrderTxService)에서 함께 부르며,
	 * 그 경로는 상태 전이(만료·취소는 끝 상태라 되돌아오지 않는다)로 주문마다 한 번만 실행된다.
	 */
	public void restore(Long orderId, Long memberId, long pointsUsed) {
		memberCouponRepository.restoreByOrderId(orderId);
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

	/** 주문 상품을 모두 반품했을 때 그 주문에 쓴 쿠폰을 되돌린다(#258). 쿠폰을 쓰지 않았으면 아무것도 하지 않는다. */
	public void restoreCoupon(Long orderId) {
		memberCouponRepository.restoreByOrderId(orderId);
	}

	@Transactional(readOnly = true)
	public long balanceOf(Long memberId) {
		return Optional.ofNullable(pointHistoryRepository.findBalance(memberId)).orElse(0L);
	}

	/**
	 * 주문에 쓸 쿠폰·적립금
	 *
	 * @param memberCouponId 쓸 쿠폰(받은 쿠폰 ID). 없으면 null
	 * @param discount       쿠폰 할인 금액(원)
	 * @param points         쓸 적립금(원)
	 */
	public record Benefits(Long memberCouponId, long discount, long points) {

		public static final Benefits NONE = new Benefits(null, 0, 0);

		public boolean any() {
			return memberCouponId != null || points > 0;
		}
	}
}
