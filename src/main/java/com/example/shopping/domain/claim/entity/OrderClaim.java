package com.example.shopping.domain.claim.entity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.example.shopping.domain.order.entity.Order;
import com.example.shopping.domain.order.entity.OrderItem;
import com.example.shopping.global.entity.BaseTimeEntity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 취소·반품·교환 신청(#258). 주문마다 처리가 끝나지 않은(접수·처리 중) 신청은 하나다.
 * 상태와 환불 진행은 조건부 UPDATE(OrderClaimRepository)로만 바꿔 같은 신청을 두 번 완료·환불하지 않는다.
 */
@Entity
@Table(name = "order_claim")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderClaim extends BaseTimeEntity {

	/** 첨부 파일 하나의 최대 크기(바이트). 웹 화면의 제한과 같다. */
	public static final long MAX_ATTACHMENT_BYTES = 6_000_000;
	public static final int MAX_ATTACHMENTS = 5;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "order_id", nullable = false)
	private Long orderId;

	// 고객 화면과 관리자 검색에 쓰려고 옮겨 둔 주문번호
	@Column(name = "order_no", nullable = false, length = 40)
	private String orderNo;

	@Column(name = "member_id", nullable = false)
	private Long memberId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 10)
	private ClaimType type;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 12)
	private ClaimStatus status;

	@Column(nullable = false, length = 100)
	private String reason;

	@Column(nullable = false, length = 1000)
	private String description;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "return_method", length = 10)
	private ClaimReturnMethod returnMethod;

	@Embedded
	private ClaimReturnAddress returnAddress;

	@OneToMany(mappedBy = "claim", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	private List<OrderClaimItem> items = new ArrayList<>();

	@ElementCollection
	@CollectionTable(name = "order_claim_attachment", joinColumns = @JoinColumn(name = "claim_id"))
	@OrderColumn(name = "attachment_order")
	private List<ClaimAttachment> attachments = new ArrayList<>();

	// 회수 송장. 직접 발송(DIRECT)이면 고객이, 방문 회수(PICKUP)면 관리자가 넣는다.
	@Column(name = "return_courier", length = 50)
	private String returnCourier;

	@Column(name = "return_tracking_number", length = 50)
	private String returnTrackingNumber;

	// 교환 상품을 보낸 송장. 관리자가 넣는다.
	@Column(name = "exchange_courier", length = 50)
	private String exchangeCourier;

	@Column(name = "exchange_tracking_number", length = 50)
	private String exchangeTrackingNumber;

	@ColumnDefault("''")
	@Column(name = "admin_memo", nullable = false, length = 2000)
	private String adminMemo = "";

	// 반품: 환불에서 뺀 반품 배송비. 교환: 고객이 낼 교환 배송비(안내). 고객이 내지 않으면 0
	@ColumnDefault("0")
	@Column(name = "shipping_fee", nullable = false)
	private long shippingFee;

	// 반품: 결제 수단으로 돌려준(돌려줄) 금액. 처음 배송비를 돌려줬으면 들어 있다.
	@ColumnDefault("0")
	@Column(name = "refund_amount", nullable = false)
	private long refundAmount;

	// 반품: 적립금으로 돌려준(돌려줄) 금액. 반품 배송비가 결제 수단 환불보다 크면 모자란 만큼 여기서 뺀다.
	@ColumnDefault("0")
	@Column(name = "refund_points", nullable = false)
	private long refundPoints;

	// 반품한 상품 금액에 나눠 붙인 적립금 몫(배송비를 빼기 전). 다음 반품의 몫을 정할 때 쓴다.
	@ColumnDefault("0")
	@Column(name = "points_share", nullable = false)
	private long pointsShare;

	// 반품한 상품에 나눠 붙인 할인 몫(쿠폰·사업자 회원·첫 구매 할인, #283). 돌려주지 않는다(주문 상품을 모두 반품하면 쿠폰 설정대로
	// 쿠폰을 되돌린다).
	@ColumnDefault("0")
	@Column(name = "coupon_discount_share", nullable = false)
	private long couponDiscountShare;

	// refundAmount에 들어 있는 처음 배송비. 판매자 사유로 남은 상품을 모두 반품했을 때만 돌려준다.
	@ColumnDefault("0")
	@Column(name = "shipping_fee_refund", nullable = false)
	private long shippingFeeRefund;

	// 반품 상품을 재고로 되돌리는지. 반품을 완료하기 전에는 null
	@Column(name = "restock")
	private Boolean restock;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "refund_status", length = 10)
	private ClaimRefundStatus refundStatus;

	@Column(name = "refund_idempotency_key", length = 64)
	private String refundIdempotencyKey;

	// 환불을 요청할 때의 결제 잔액. 결과를 모를 때 PG 잔액과 비교해 환불됐는지 본다.
	@Column(name = "refund_balance_before")
	private Long refundBalanceBefore;

	@Column(name = "refund_requested_at")
	private LocalDateTime refundRequestedAt;

	@Column(name = "completed_at")
	private LocalDateTime completedAt;

	// 보유 기간이 지나 회수지·설명·메모를 지운 시각(#134). PersonalDataRetentionCleaner만 채운다.
	@Column(name = "personal_data_purged_at")
	private LocalDateTime personalDataPurgedAt;

	public static OrderClaim create(Order order, ClaimType type, String reason, String description,
			ClaimReturnMethod returnMethod, ClaimReturnAddress returnAddress) {
		OrderClaim claim = new OrderClaim();
		claim.orderId = order.getId();
		claim.orderNo = order.getOrderNo();
		claim.memberId = order.getMemberId();
		claim.type = type;
		claim.status = ClaimStatus.REQUESTED;
		claim.reason = reason;
		claim.description = description;
		claim.returnMethod = returnMethod;
		claim.returnAddress = returnAddress;
		return claim;
	}

	/**
	 * @param exchangeSkuId      교환으로 보낼 다른 옵션. 같은 옵션이거나 교환이 아니면 null
	 * @param exchangeOptionName 그 옵션의 이름
	 */
	public void addItem(OrderItem orderItem, Long productId, int quantity, Long exchangeSkuId,
			String exchangeOptionName) {
		items.add(OrderClaimItem.create(this, orderItem.getId(), productId, orderItem.getSkuId(),
				orderItem.getProductName(), orderItem.getOptionName(), orderItem.getOrderPrice(), quantity,
				exchangeSkuId, exchangeOptionName));
	}

	public void addAttachment(String fileName, String mimeType, long sizeBytes) {
		attachments.add(ClaimAttachment.of(fileName, mimeType, sizeBytes));
	}

	/** 고객 이미지 업로드(1-3)로 올린 파일을 붙인다. 비공개로 저장한 사진은 url 없이 storageKey만 있다(#286). */
	public void addAttachment(String fileName, String mimeType, long sizeBytes, String fileKey, String url,
			String storageKey) {
		attachments.add(ClaimAttachment.of(fileName, mimeType, sizeBytes, fileKey, url, storageKey));
	}

	/** 신청한 상품 금액(주문할 때의 단가 × 수량의 합계) */
	public long itemAmount() {
		long sum = 0;
		for (OrderClaimItem item : items) {
			sum = Math.addExact(sum, item.amount());
		}
		return sum;
	}

	public void changeAdminMemo(String adminMemo) {
		this.adminMemo = adminMemo;
	}

	/** 회수 송장. null인 항목은 바꾸지 않는다. */
	public void registerReturnInvoice(String courier, String trackingNumber) {
		if (courier != null) {
			this.returnCourier = courier;
		}
		if (trackingNumber != null) {
			this.returnTrackingNumber = trackingNumber;
		}
	}

	/** 교환 상품 발송 송장. null인 항목은 바꾸지 않는다. */
	public void registerExchangeInvoice(String courier, String trackingNumber) {
		if (courier != null) {
			this.exchangeCourier = courier;
		}
		if (trackingNumber != null) {
			this.exchangeTrackingNumber = trackingNumber;
		}
	}
}
