package com.example.shopping.domain.order.entity;

import org.hibernate.annotations.ColumnDefault;

import com.example.shopping.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 장바구니 예상 금액과 주문 금액에 함께 쓰는 배송비 정책. 관리자가 바꾸며 한 행만 둔다.
 * 할인 정책은 없다. 정책을 바꿔도 이미 만든 주문의 금액은 그대로다(주문에 그 시점의 배송비를 저장한다).
 * 제주·도서산간 추가 배송비(#254)는 켜야 받고, 무료배송이어도 받는다. 반품·교환 배송비는 반품·교환 신청에서 쓴다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ShippingPolicy extends BaseTimeEntity {

	public static final long ID = 1L;
	// 관리자가 정하기 전 기본값: 상품 금액 10만 원 미만이면 배송비 5,000원
	static final long DEFAULT_SHIPPING_FEE = 5_000;
	static final long DEFAULT_FREE_SHIPPING_THRESHOLD = 100_000;
	// 제주특별자치도 우편번호 범위
	static final int JEJU_ZIP_START = 63000;
	static final int JEJU_ZIP_END = 63644;

	@Id
	private Long id;

	@Column(nullable = false)
	private long shippingFee;

	/** 상품 금액이 이 값 이상이면 무료배송. null이면 금액과 관계없이 배송비를 받는다. */
	private Long freeShippingThreshold;

	@ColumnDefault("false")
	@Column(nullable = false)
	private boolean remoteAreaFeeEnabled;

	@ColumnDefault("0")
	@Column(nullable = false)
	private long jejuExtraFee;

	@ColumnDefault("0")
	@Column(nullable = false)
	private long islandExtraFee;

	/** 도서산간 우편번호 범위. 쉼표나 줄바꿈으로 구분한다(예: 40200-40240, 23100). 없으면 빈 문자열 */
	@ColumnDefault("''")
	@Column(nullable = false, length = 4000)
	private String islandZipRanges = "";

	@ColumnDefault("0")
	@Column(nullable = false)
	private long returnShippingFee;

	@ColumnDefault("0")
	@Column(nullable = false)
	private long exchangeShippingFee;

	/** 여러 상품을 한 번에 반품하면 반품 배송비를 한 번만 받는다. */
	@ColumnDefault("true")
	@Column(nullable = false)
	private boolean combineReturnShipping = true;

	public static ShippingPolicy defaults() {
		ShippingPolicy policy = new ShippingPolicy();
		policy.id = ID;
		policy.change(DEFAULT_SHIPPING_FEE, DEFAULT_FREE_SHIPPING_THRESHOLD);
		return policy;
	}

	public void change(long shippingFee, Long freeShippingThreshold) {
		this.shippingFee = shippingFee;
		this.freeShippingThreshold = freeShippingThreshold;
	}

	/** 지역별 추가 배송비·반품·교환 배송비 변경(#254). null인 값은 그대로 둔다. */
	public void changeExtraFees(Boolean remoteAreaFeeEnabled, Long jejuExtraFee, Long islandExtraFee,
			String islandZipRanges, Long returnShippingFee, Long exchangeShippingFee, Boolean combineReturnShipping) {
		if (remoteAreaFeeEnabled != null) {
			this.remoteAreaFeeEnabled = remoteAreaFeeEnabled;
		}
		if (jejuExtraFee != null) {
			this.jejuExtraFee = jejuExtraFee;
		}
		if (islandExtraFee != null) {
			this.islandExtraFee = islandExtraFee;
		}
		if (islandZipRanges != null) {
			this.islandZipRanges = ZipRanges.normalize(islandZipRanges);
		}
		if (returnShippingFee != null) {
			this.returnShippingFee = returnShippingFee;
		}
		if (exchangeShippingFee != null) {
			this.exchangeShippingFee = exchangeShippingFee;
		}
		if (combineReturnShipping != null) {
			this.combineReturnShipping = combineReturnShipping;
		}
	}

	/** 우편번호의 추가 배송비 지역. 다섯 자리 숫자가 아니면 NONE */
	public RemoteArea remoteAreaOf(String zipCode) {
		Integer zip = ZipRanges.parse(zipCode);
		if (zip == null) {
			return RemoteArea.NONE;
		}
		if (zip >= JEJU_ZIP_START && zip <= JEJU_ZIP_END) {
			return RemoteArea.JEJU;
		}
		return ZipRanges.contains(islandZipRanges, zip) ? RemoteArea.ISLAND : RemoteArea.NONE;
	}

	/** 배송지의 추가 배송비. 꺼 두었거나 추가 배송비 지역이 아니면 0 */
	public long remoteAreaFeeFor(String zipCode) {
		if (!remoteAreaFeeEnabled) {
			return 0;
		}
		return switch (remoteAreaOf(zipCode)) {
			case JEJU -> jejuExtraFee;
			case ISLAND -> islandExtraFee;
			case NONE -> 0;
		};
	}

	/** 상품 금액에 붙는 배송비. 주문할 상품이 없거나 무료배송 기준 이상이면 0 */
	public long shippingFeeFor(long itemAmount) {
		if (itemAmount <= 0 || (freeShippingThreshold != null && itemAmount >= freeShippingThreshold)) {
			return 0;
		}
		return shippingFee;
	}
}
