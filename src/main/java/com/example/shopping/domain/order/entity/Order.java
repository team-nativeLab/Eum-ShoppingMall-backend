package com.example.shopping.domain.order.entity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.example.shopping.domain.member.entity.Member;
import com.example.shopping.domain.product.entity.ProductShipping;
import com.example.shopping.global.entity.BaseTimeEntity;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.validation.ValidationPatterns;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "orders", uniqueConstraints = @UniqueConstraint(columnNames = { "member_id", "idempotency_key" }))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order extends BaseTimeEntity {

	private static final int ORDER_NAME_MAX_LENGTH = 200;

	/** 한 주문의 최대 결제 금액(1조 원). 수량에 상한이 없으므로 금액 계산이 long 범위를 넘지 않게 막는 마지막 선이다. */
	public static final long MAX_TOTAL_AMOUNT = ValidationPatterns.MAX_PRICE;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// 서버가 생성하는 추측 불가 주문번호. PG의 orderId로도 쓴다.
	@Column(nullable = false, unique = true, length = 40)
	private String orderNo;

	@Column(name = "member_id", nullable = false)
	private Long memberId;

	// DB에 FK 제약(orders.member_id → member.id)을 걸기 위한 읽기 전용 연관. 값은 위의 memberId로만 넣는다.
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "member_id", insertable = false, updatable = false,
			foreignKey = @ForeignKey(name = "fk_orders_member"))
	private Member member;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 30)
	private OrderStatus status = OrderStatus.PENDING;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "cancel_previous_status", length = 30)
	private OrderStatus cancelPreviousStatus;

	@Column(name = "cancel_requested_at")
	private LocalDateTime cancelRequestedAt;

	@Column(name = "cancel_idempotency_key", length = 300)
	private String cancelIdempotencyKey;

	@Column(name = "cancel_reason", length = 200)
	private String cancelReason;

	@Column(name = "cancelled_by_member_id")
	private Long cancelledByMemberId;

	@Column(name = "cancelled_at")
	private LocalDateTime cancelledAt;

	// 최종 결제 금액 = itemAmount - discountAmount - pointsUsed + shippingFee (서버 계산값만 신뢰)
	// discountAmount = couponDiscountAmount + businessDiscountAmount + firstPurchaseDiscountAmount(#283)
	@Column(nullable = false)
	private long totalAmount;

	@Column(nullable = false)
	private long itemAmount;

	// 할인 합계(#256, #283). 쿠폰·사업자 회원·첫 구매 할인을 모두 더한 값이고 할인이 없으면 0
	@Column(nullable = false)
	private long discountAmount;

	// 쿠폰 할인(상품 쿠폰 + 주문 쿠폰, #283)
	@ColumnDefault("0")
	@Column(nullable = false)
	private long couponDiscountAmount;

	// 사업자 회원 할인(#283)
	@ColumnDefault("0")
	@Column(nullable = false)
	private long businessDiscountAmount;

	// 첫 구매 할인(#283)
	@ColumnDefault("0")
	@Column(nullable = false)
	private long firstPurchaseDiscountAmount;

	// 쓴 적립금(#256). 주문이 결제 전에 끝나거나 전액 취소되면 돌려준다.
	@ColumnDefault("0")
	@Column(nullable = false)
	private long pointsUsed;

	// 쓴 주문 쿠폰(받은 쿠폰 ID, #256). 쓰지 않았으면 null. 상품 쿠폰은 주문 상품(OrderItem.memberCouponId)에 있다(#283).
	private Long memberCouponId;

	@Column(nullable = false)
	private long shippingFee;

	// shippingFee에 들어 있는 제주·도서산간 추가 배송비(#254)
	@ColumnDefault("0")
	@Column(nullable = false)
	private long remoteAreaFee;

	@Column(nullable = false, length = ORDER_NAME_MAX_LENGTH)
	private String orderName;

	@Embedded
	private ShippingAddress shippingAddress;

	// 이 시각까지 결제하지 않으면 주문을 만료시키고 잡아 둔 재고를 되돌린다.
	@Column(nullable = false)
	private LocalDateTime expiresAt;

	private LocalDateTime paidAt;

	// 관리자가 배송 처리할 때 등록하는 송장 정보
	@Column(length = 50)
	private String courier;

	@Column(length = 50)
	private String trackingNumber;

	// 관리자 내부 메모(#223). 고객에게 보이지 않고, 보관 기간이 지나면 배송지와 함께 지운다.
	@ColumnDefault("''")
	@Column(nullable = false, length = 2000)
	private String adminMemo = "";

	// 주문 버튼을 여러 번 눌러도 주문이 하나만 생기도록 프론트가 보내는 키. 회원별로 유일하다.
	@Column(name = "idempotency_key", length = 100)
	private String idempotencyKey;

	// 보유 기간이 지나 배송지 개인정보를 지운 시각(#134). PersonalDataRetentionCleaner만 채운다.
	private LocalDateTime personalDataPurgedAt;

	@Version
	private long version;

	// 품목은 등록 순(ID 순)으로 읽는다. 발주 관리의 라인 번호(lineIndex)가 주문 상세의 품목 순서와 같아야 한다.
	@OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id ASC")
	private List<OrderItem> items = new ArrayList<>();

	public static Order create(Long memberId, String orderNo, ShippingAddress shippingAddress,
			LocalDateTime expiresAt, String idempotencyKey) {
		Order order = new Order();
		order.memberId = memberId;
		order.orderNo = orderNo;
		order.shippingAddress = shippingAddress;
		order.expiresAt = expiresAt;
		order.idempotencyKey = idempotencyKey;
		return order;
	}

	/** 주문 시점의 상품명·옵션명·단가를 그대로 남긴다. */
	public void addItem(Long skuId, String productName, String optionName, long price, int quantity) {
		items.add(OrderItem.create(this, skuId, productName, optionName, price, quantity));
	}

	/**
	 * 품목을 다 담은 뒤 금액과 주문명을 확정한다. 배송비는 주문 시점의 정책으로 정해 저장한다. 금액이 상한을 넘으면 거절한다.
	 *
	 * @param itemShipping 품목마다(items와 같은 순서) 그 상품의 배송비 설정(#283)
	 */
	public void finalizeAmounts(ShippingPolicy shippingPolicy, List<ProductShipping> itemShipping) {
		finalizeAmounts(shippingPolicy, shippingAddress.getZipCode(), itemShipping);
	}

	/**
	 * 배송지 우편번호로 금액을 확정한다. 주문서 미리 계산(#256)은 배송지 없이 저장하지 않는 주문으로 같은 계산을 한다.
	 *
	 * @param zipCode      추가 배송비를 정할 우편번호. 없으면 null(추가 배송비 0)
	 * @param itemShipping 품목마다(items와 같은 순서) 그 상품의 배송비 설정(#283)
	 */
	public void finalizeAmounts(ShippingPolicy shippingPolicy, String zipCode, List<ProductShipping> itemShipping) {
		if (itemShipping.size() != items.size()) {
			throw new IllegalArgumentException("품목마다 배송비 설정이 있어야 합니다.");
		}
		try {
			long sum = 0;
			List<ShippingPolicy.Line> lines = new ArrayList<>();
			for (int i = 0; i < items.size(); i++) {
				OrderItem item = items.get(i);
				long amount = Math.multiplyExact(item.getOrderPrice(), item.getQuantity());
				sum = Math.addExact(sum, amount);
				lines.add(new ShippingPolicy.Line(itemShipping.get(i), amount));
			}
			this.itemAmount = sum;
			// 제주·도서산간 추가 배송비는 무료배송이어도 받고, 상품별 배송비 상품이 있어도 주문마다 한 번 받는다(#254, #283).
			this.remoteAreaFee = shippingPolicy.remoteAreaFeeFor(zipCode);
			this.shippingFee = Math.addExact(shippingPolicy.shippingFeeFor(lines), remoteAreaFee);
			this.totalAmount = Math.addExact(sum, shippingFee);
		} catch (ArithmeticException e) {
			throw new BusinessException(ErrorCode.ORDER_AMOUNT_TOO_LARGE);
		}
		if (totalAmount > MAX_TOTAL_AMOUNT) {
			throw new BusinessException(ErrorCode.ORDER_AMOUNT_TOO_LARGE);
		}

		String suffix = items.size() > 1 ? " 외 " + (items.size() - 1) + "건" : "";
		String firstName = items.get(0).getProductName();
		int maxNameLength = ORDER_NAME_MAX_LENGTH - suffix.length();
		this.orderName = (firstName.length() > maxNameLength ? firstName.substring(0, maxNameLength) : firstName)
				+ suffix;
	}

	/**
	 * 금액을 확정한 뒤(finalizeAmounts) 할인과 적립금을 반영한다(#256, #283). 배송비는 할인 전 상품 금액으로 정한 그대로다.
	 * 주문 상품마다 나눈 몫(items와 같은 순서)을 함께 저장해 반품 환불이 그 상품의 몫만큼 돌려주게 한다.
	 *
	 * @param memberCouponId 쓴 주문 쿠폰. 없으면 null
	 * @param itemBenefits   주문 상품마다 나눈 할인·적립금과 상품 쿠폰
	 */
	public void applyBenefits(Long memberCouponId, List<OrderItem.Benefit> itemBenefits) {
		if (itemBenefits.size() != items.size()) {
			throw new IllegalArgumentException("주문 상품마다 할인 몫이 있어야 합니다.");
		}
		long coupon = 0;
		long business = 0;
		long first = 0;
		long points = 0;
		for (int i = 0; i < items.size(); i++) {
			OrderItem.Benefit benefit = itemBenefits.get(i);
			items.get(i).applyBenefit(benefit);
			coupon += benefit.couponDiscount();
			business += benefit.businessDiscount();
			first += benefit.firstPurchaseDiscount();
			points += benefit.points();
		}
		long discount = coupon + business + first;
		if (discount + points > itemAmount) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		this.memberCouponId = memberCouponId;
		this.couponDiscountAmount = coupon;
		this.businessDiscountAmount = business;
		this.firstPurchaseDiscountAmount = first;
		this.discountAmount = discount;
		this.pointsUsed = points;
		this.totalAmount = itemAmount - discount - points + shippingFee;
	}

	public boolean isExpired(LocalDateTime now) {
		return status == OrderStatus.EXPIRED || (status == OrderStatus.PENDING && expiresAt.isBefore(now));
	}

	/** 상태 머신(OrderStatus)이 허용하는 전이만 받아들인다. */
	public void changeStatus(OrderStatus next) {
		if (!status.canTransitTo(next)) {
			throw new BusinessException(ErrorCode.INVALID_ORDER_STATUS);
		}
		this.status = next;
	}

	public void changeAdminMemo(String adminMemo) {
		this.adminMemo = adminMemo;
	}

	/** null인 항목은 바꾸지 않는다. */
	public void registerInvoice(String courier, String trackingNumber) {
		if (courier != null) {
			this.courier = courier;
		}
		if (trackingNumber != null) {
			this.trackingNumber = trackingNumber;
		}
	}

	/** 결제 전 주문을 관리자가 만료시킬 때 취소 이력을 저장한다. */
	public void recordAdminCancellation(String reason, Long adminId) {
		this.cancelReason = reason;
		this.cancelledByMemberId = adminId;
		this.cancelledAt = LocalDateTime.now();
	}
}
