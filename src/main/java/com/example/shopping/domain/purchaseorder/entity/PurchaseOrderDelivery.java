package com.example.shopping.domain.purchaseorder.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 주문 품목 하나를 발주처에 보낸 상태(#314). 한 번도 보내려 하지 않은 품목은 행이 없다.
 * 주문 품목(order_item)은 취소·반품 때 모든 칸을 다시 쓰므로, 보내는 중인 상태가 덮이지 않게 따로 둔다.
 */
@Entity
@Table(name = "purchase_order_delivery")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PurchaseOrderDelivery {

	@Id
	private Long orderItemId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private PurchaseDeliveryStatus status;

	// 실제로 보내 본 횟수. 설정이 없어 보내 보지 못한 것은 세지 않는다.
	@Column(nullable = false)
	private int attemptCount;

	// 마지막으로 보내 본 시각. 보내 본 적이 없으면 null
	private LocalDateTime lastAttemptedAt;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 40)
	private PurchaseDeliveryFailure failureReason;

	// 발주서에 적은 번호. 한 번에 보낸 품목끼리 같다. 보내 본 적이 없으면 null
	@Column(length = 40)
	private String deliveryNo;

	public static PurchaseOrderDelivery of(Long orderItemId) {
		PurchaseOrderDelivery delivery = new PurchaseOrderDelivery();
		delivery.orderItemId = orderItemId;
		delivery.status = PurchaseDeliveryStatus.FAILED;
		return delivery;
	}

	/** 보내기 시작한다. 이 상태를 저장한 뒤에만 실제로 보낸다. */
	public void start(String deliveryNo, LocalDateTime now) {
		this.status = PurchaseDeliveryStatus.SENDING;
		this.attemptCount++;
		this.lastAttemptedAt = now;
		this.failureReason = null;
		this.deliveryNo = deliveryNo;
	}

	/** 보내 보기 전에 막혔다. */
	public void block(PurchaseDeliveryFailure reason) {
		this.status = PurchaseDeliveryStatus.FAILED;
		this.failureReason = reason;
	}

	public void succeed() {
		this.status = PurchaseDeliveryStatus.SENT;
		this.failureReason = null;
	}

	/** @param reason RESULT_UNKNOWN이면 갔는지 알 수 없는 것이고, 나머지는 가지 않은 것이 확실하다. */
	public void fail(PurchaseDeliveryFailure reason) {
		this.status = reason == PurchaseDeliveryFailure.RESULT_UNKNOWN ? PurchaseDeliveryStatus.UNKNOWN
				: PurchaseDeliveryStatus.FAILED;
		this.failureReason = reason;
	}
}
