package com.example.shopping.domain.benefit.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 회원이 받은 쿠폰(#256). 한 회원은 같은 쿠폰을 한 장만 받는다. 주문에 쓰면 usedAt·usedOrderId를 채우고,
 * 그 주문이 결제 전에 만료되거나 취소되면 되돌린다.
 */
@Entity
@Table(name = "member_coupon", uniqueConstraints = @UniqueConstraint(name = "uk_member_coupon_member_coupon",
		columnNames = { "member_id", "coupon_id" }))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberCoupon {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long memberId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "coupon_id", nullable = false)
	private Coupon coupon;

	@Column(nullable = false)
	private LocalDateTime issuedAt;

	@Column(nullable = false)
	private LocalDateTime expiresAt;

	private LocalDateTime usedAt;

	private Long usedOrderId;

	public static MemberCoupon issue(Long memberId, Coupon coupon, LocalDateTime now) {
		MemberCoupon memberCoupon = new MemberCoupon();
		memberCoupon.memberId = memberId;
		memberCoupon.coupon = coupon;
		memberCoupon.issuedAt = now;
		memberCoupon.expiresAt = coupon.expiresAtFor(now);
		return memberCoupon;
	}

	/** 쓴 쿠폰은 USED, 유효기간이 지났으면 EXPIRED, 관리자가 중지했으면 PAUSED, 아니면 AVAILABLE */
	public MemberCouponStatus statusAt(LocalDateTime now) {
		if (usedAt != null) {
			return MemberCouponStatus.USED;
		}
		if (now.isAfter(expiresAt)) {
			return MemberCouponStatus.EXPIRED;
		}
		return coupon.isPaused() ? MemberCouponStatus.PAUSED : MemberCouponStatus.AVAILABLE;
	}
}
