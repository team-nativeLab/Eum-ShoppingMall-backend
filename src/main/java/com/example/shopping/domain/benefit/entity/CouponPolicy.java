package com.example.shopping.domain.benefit.entity;

import org.hibernate.annotations.ColumnDefault;

import com.example.shopping.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 쿠폰 사용 설정(#283). 관리자가 바꾸며 한 행만 둔다. 저장하기 전에는 모두 허용(true)이다.
 * 바꾸면 이후 주문과 그 뒤에 끝나는 주문(취소·반품)에 적용한다.
 */
@Entity
@Table(name = "coupon_policy")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CouponPolicy extends BaseTimeEntity {

	public static final long ID = 1L;

	@Id
	private Long id;

	/** 상품 쿠폰과 주문 쿠폰을 한 주문에 함께 쓸 수 있는지 */
	@ColumnDefault("true")
	@Column(nullable = false)
	private boolean allowProductAndOrderCoupon = true;

	/** 쿠폰과 적립금을 한 주문에 함께 쓸 수 있는지 */
	@ColumnDefault("true")
	@Column(nullable = false)
	private boolean allowCouponWithPoints = true;

	/** 결제한 주문을 모두 취소하면 쓴 쿠폰을 돌려주는지. 결제 전에 끝난 주문(만료·결제 전 취소)은 늘 돌려준다 */
	@ColumnDefault("true")
	@Column(nullable = false)
	private boolean restoreOnCancel = true;

	/** 주문 상품을 모두 반품하면 쓴 쿠폰을 돌려주는지. 일부만 반품하면 돌려주지 않는다 */
	@ColumnDefault("true")
	@Column(nullable = false)
	private boolean restoreOnFullReturn = true;

	public static CouponPolicy defaults() {
		CouponPolicy policy = new CouponPolicy();
		policy.id = ID;
		return policy;
	}

	public void change(boolean allowProductAndOrderCoupon, boolean allowCouponWithPoints, boolean restoreOnCancel,
			boolean restoreOnFullReturn) {
		this.allowProductAndOrderCoupon = allowProductAndOrderCoupon;
		this.allowCouponWithPoints = allowCouponWithPoints;
		this.restoreOnCancel = restoreOnCancel;
		this.restoreOnFullReturn = restoreOnFullReturn;
	}
}
