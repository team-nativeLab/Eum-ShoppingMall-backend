package com.example.shopping.domain.benefit.entity;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.example.shopping.global.entity.BaseTimeEntity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 쇼핑몰 공통 할인 설정(#283): 사업자 회원 할인과 첫 구매 할인. 관리자가 바꾸며 한 행만 둔다. 저장하기 전에는 둘 다 꺼져 있다.
 * 바꿔도 이미 만든 주문의 금액은 그대로다(주문에 그때의 할인을 저장한다).
 */
@Entity
@Table(name = "discount_policy")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DiscountPolicy extends BaseTimeEntity {

	public static final long ID = 1L;

	@Id
	private Long id;

	@ColumnDefault("false")
	@Column(nullable = false)
	private boolean businessDiscountEnabled;

	/** 사업자 회원 할인율(%) */
	@ColumnDefault("0")
	@Column(nullable = false)
	private int businessDiscountRate;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@ColumnDefault("'ALL'")
	@Column(nullable = false, length = 12)
	private BusinessDiscountScope businessDiscountScope = BusinessDiscountScope.ALL;

	/** 사업자 회원 할인을 적용할 카테고리. businessDiscountScope가 CATEGORIES일 때만 쓰고 하위 카테고리도 포함한다 */
	@ElementCollection
	@CollectionTable(name = "discount_policy_category", joinColumns = @JoinColumn(name = "discount_policy_id"),
			foreignKey = @ForeignKey(name = "fk_discount_policy_category_policy"))
	@Column(name = "category_id", nullable = false)
	private Set<Long> businessCategoryIds = new HashSet<>();

	/** 쿠폰을 쓴 주문에도 사업자 회원 할인을 함께 하는지. false면 쿠폰을 쓰면 사업자 회원 할인을 하지 않는다 */
	@ColumnDefault("true")
	@Column(nullable = false)
	private boolean businessCouponStacking = true;

	@ColumnDefault("false")
	@Column(nullable = false)
	private boolean firstPurchaseEnabled;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@ColumnDefault("'RATE'")
	@Column(nullable = false, length = 10)
	private CouponBenefitType firstPurchaseBenefitType = CouponBenefitType.RATE;

	/** 첫 구매 할인 값. RATE면 %, AMOUNT면 원 */
	@ColumnDefault("0")
	@Column(nullable = false)
	private long firstPurchaseBenefitValue;

	/** 첫 구매 할인의 최대 할인 금액(원). null이면 제한 없음 */
	private Long firstPurchaseMaxDiscountAmount;

	/** 첫 구매 할인을 받을 최소 상품 금액(원, 할인 전) */
	@ColumnDefault("0")
	@Column(nullable = false)
	private long firstPurchaseMinimumOrderAmount;

	/** 쿠폰을 쓴 주문에도 첫 구매 할인을 함께 하는지. false면 쿠폰을 쓰면 첫 구매 할인을 하지 않는다 */
	@ColumnDefault("true")
	@Column(nullable = false)
	private boolean firstPurchaseCouponStacking = true;

	public static DiscountPolicy defaults() {
		DiscountPolicy policy = new DiscountPolicy();
		policy.id = ID;
		return policy;
	}

	public void changeBusiness(boolean enabled, int rate, BusinessDiscountScope scope, Collection<Long> categoryIds,
			boolean couponStacking) {
		this.businessDiscountEnabled = enabled;
		this.businessDiscountRate = rate;
		this.businessDiscountScope = scope;
		this.businessCategoryIds.clear();
		if (scope == BusinessDiscountScope.CATEGORIES) {
			this.businessCategoryIds.addAll(categoryIds);
		}
		this.businessCouponStacking = couponStacking;
	}

	public void changeFirstPurchase(boolean enabled, CouponBenefitType benefitType, long benefitValue,
			Long maxDiscountAmount, long minimumOrderAmount, boolean couponStacking) {
		this.firstPurchaseEnabled = enabled;
		this.firstPurchaseBenefitType = benefitType;
		this.firstPurchaseBenefitValue = benefitValue;
		this.firstPurchaseMaxDiscountAmount = maxDiscountAmount;
		this.firstPurchaseMinimumOrderAmount = minimumOrderAmount;
		this.firstPurchaseCouponStacking = couponStacking;
	}

	/** 첫 구매 할인 금액. 할인할 금액(base)과 최대 할인을 넘지 않는다. 쿠폰 할인과 같은 계산이다 */
	public long firstPurchaseDiscountFor(long base) {
		return DiscountMath.discount(firstPurchaseBenefitType, firstPurchaseBenefitValue,
				firstPurchaseMaxDiscountAmount, base);
	}
}
