package com.example.shopping.domain.benefit.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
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
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 관리자가 만든 쿠폰(#256). 회원에게 발급한 쿠폰은 MemberCoupon이다.
 * 할인은 적용 대상 상품 금액에 적용한다(정액은 그 금액, 정률은 금액 × 비율, 최대 할인과 그 금액을 넘지 않음).
 * 상품 쿠폰(PRODUCT)은 주문 상품 한 줄에, 주문 쿠폰(ORDER)은 적용 대상 상품 금액의 합계에 적용한다(#283).
 * 상태(진행·예정·중지·종료)는 저장하지 않고 중지 여부와 기간으로 계산한다.
 */
@Entity
@Table(name = "coupon")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Coupon extends BaseTimeEntity {

	/** 기간·발급일 기준 유효기간이 끝나는 시각(그날 23:59:59) */
	private static final LocalTime END_OF_DAY = LocalTime.of(23, 59, 59);

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 100)
	private String name;

	/** 대문자로 저장한다. 코드 등록은 대소문자를 가리지 않는다. */
	@Column(nullable = false, length = 50)
	private String code;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 10)
	private CouponBenefitType benefitType;

	@Column(nullable = false)
	private long benefitValue;

	/** 정률 할인의 최대 할인 금액. null이면 상품 금액까지 */
	private Long maxDiscountAmount;

	@Column(nullable = false)
	private long minimumOrderAmount;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 10)
	private CouponIssueMethod issueMethod;

	/** 발급할 수 있는 최대 수. null이면 제한 없음 */
	private Integer issueLimit;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 12)
	private CouponValidityMode validityMode;

	/** 발급일 기준 유효기간(일). validityMode가 ISSUE_DAYS일 때만 있다. */
	private Integer validityDays;

	/** 발급(다운로드·코드 등록·자동 발급)을 받는 기간. 기간 기준 쿠폰은 endsAt까지 쓸 수 있다. */
	@Column(nullable = false)
	private LocalDate startsAt;

	@Column(nullable = false)
	private LocalDate endsAt;

	@ColumnDefault("0")
	@Column(nullable = false)
	private boolean paused;

	@ColumnDefault("''")
	@Column(nullable = false, length = 1000)
	private String notice = "";

	/** 발급한 수. 발급 제한을 넘지 않게 조건부 UPDATE(CouponRepository.increaseIssued)로만 늘린다. */
	@ColumnDefault("0")
	@Column(nullable = false)
	private int issuedCount;

	/** 쿠폰 종류(#283). 이 기능 전에 만든 쿠폰은 주문 쿠폰이다. */
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@ColumnDefault("'ORDER'")
	@Column(nullable = false, length = 10)
	private CouponType couponType = CouponType.ORDER;

	/** 쓸 수 있는 상품(#283) */
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@ColumnDefault("'ALL'")
	@Column(nullable = false, length = 12)
	private CouponTargetType targetType = CouponTargetType.ALL;

	/** 받고 쓸 수 있는 회원(#283) */
	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@ColumnDefault("'ALL'")
	@Column(nullable = false, length = 10)
	private CouponMemberTarget memberTarget = CouponMemberTarget.ALL;

	/** targetType이 PRODUCTS일 때 쓸 수 있는 상품 */
	@ElementCollection
	@CollectionTable(name = "coupon_product", joinColumns = @JoinColumn(name = "coupon_id"),
			foreignKey = @ForeignKey(name = "fk_coupon_product_coupon"))
	@Column(name = "product_id", nullable = false)
	private Set<Long> productIds = new HashSet<>();

	/** targetType이 CATEGORIES일 때 쓸 수 있는 카테고리(하위 카테고리 포함) */
	@ElementCollection
	@CollectionTable(name = "coupon_category", joinColumns = @JoinColumn(name = "coupon_id"),
			foreignKey = @ForeignKey(name = "fk_coupon_category_coupon"))
	@Column(name = "category_id", nullable = false)
	private Set<Long> categoryIds = new HashSet<>();

	public static Coupon create(Fields fields) {
		Coupon coupon = new Coupon();
		coupon.change(fields);
		return coupon;
	}

	/** 전체 수정. 이미 발급한 쿠폰의 만료 시각은 바꾸지 않는다. */
	public void change(Fields fields) {
		this.name = fields.name();
		this.code = fields.code();
		this.benefitType = fields.benefitType();
		this.benefitValue = fields.benefitValue();
		this.maxDiscountAmount = fields.maxDiscountAmount();
		this.minimumOrderAmount = fields.minimumOrderAmount();
		this.issueMethod = fields.issueMethod();
		this.issueLimit = fields.issueLimit();
		this.validityMode = fields.validityMode();
		this.validityDays = fields.validityMode() == CouponValidityMode.ISSUE_DAYS ? fields.validityDays() : null;
		this.startsAt = fields.startsAt();
		this.endsAt = fields.endsAt();
		this.paused = fields.paused();
		this.notice = fields.notice() == null ? "" : fields.notice();
		this.couponType = fields.couponType();
		this.targetType = fields.targetType();
		this.memberTarget = fields.memberTarget();
		this.productIds.clear();
		this.categoryIds.clear();
		if (fields.targetType() == CouponTargetType.PRODUCTS) {
			this.productIds.addAll(fields.productIds());
		} else if (fields.targetType() == CouponTargetType.CATEGORIES) {
			this.categoryIds.addAll(fields.categoryIds());
		}
	}

	/**
	 * 이 상품에 쓸 수 있는지(#283)
	 *
	 * @param productId           상품 ID
	 * @param categoryAndAncestors 상품의 카테고리와 그 위 카테고리 ID 모두
	 */
	public boolean appliesTo(Long productId, Collection<Long> categoryAndAncestors) {
		return switch (targetType) {
			case ALL -> true;
			case PRODUCTS -> productIds.contains(productId);
			case CATEGORIES -> categoryAndAncestors.stream().anyMatch(categoryIds::contains);
		};
	}

	/** 이 회원이 받고 쓸 수 있는지(#283) */
	public boolean allowsMember(boolean approvedBusiness) {
		return memberTarget.allows(approvedBusiness);
	}

	/** 대상 상품·카테고리 ID를 읽어 둔다. 영속성 컨텍스트를 비우는 UPDATE 뒤에도 응답을 만들 수 있게 한다. */
	public void loadTargets() {
		productIds.size();
		categoryIds.size();
	}

	/** 대상 상품 ID(작은 것부터). PRODUCTS가 아니면 빈 목록 */
	public List<Long> sortedProductIds() {
		return productIds.stream().sorted().toList();
	}

	/** 대상 카테고리 ID(작은 것부터). CATEGORIES가 아니면 빈 목록 */
	public List<Long> sortedCategoryIds() {
		return categoryIds.stream().sorted().toList();
	}

	public CouponStatus statusOn(LocalDate today) {
		if (paused) {
			return CouponStatus.PAUSED;
		}
		if (today.isBefore(startsAt)) {
			return CouponStatus.SCHEDULED;
		}
		return today.isAfter(endsAt) ? CouponStatus.ENDED : CouponStatus.ACTIVE;
	}

	/** 지금 발급할 수 있는지(진행 중이고 발급 수가 남았는지) */
	public boolean issuableOn(LocalDate today) {
		return statusOn(today) == CouponStatus.ACTIVE && (issueLimit == null || issuedCount < issueLimit);
	}

	/** 발급한 쿠폰이 끝나는 시각. 기간 기준은 종료일, 발급일 기준은 발급일 + 유효기간의 그날 끝 */
	public LocalDateTime expiresAtFor(LocalDateTime issuedAt) {
		if (validityMode == CouponValidityMode.ISSUE_DAYS) {
			return issuedAt.toLocalDate().plusDays(validityDays).atTime(END_OF_DAY);
		}
		return endsAt.atTime(END_OF_DAY);
	}

	/** 상품 금액에 대한 할인 금액. 상품 금액과 최대 할인을 넘지 않는다. */
	public long discountFor(long itemAmount) {
		return DiscountMath.discount(benefitType, benefitValue, maxDiscountAmount, itemAmount);
	}

	public record Fields(String name, String code, CouponBenefitType benefitType, long benefitValue,
			Long maxDiscountAmount, long minimumOrderAmount, CouponIssueMethod issueMethod, Integer issueLimit,
			CouponValidityMode validityMode, Integer validityDays, LocalDate startsAt, LocalDate endsAt,
			boolean paused, String notice, CouponType couponType, CouponTargetType targetType,
			CouponMemberTarget memberTarget, Set<Long> productIds, Set<Long> categoryIds) {
	}
}
