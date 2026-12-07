package com.example.shopping.domain.product.entity;

import org.hibernate.annotations.ColumnDefault;

import com.example.shopping.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 발주처(#208). 상품을 받아 오는 거래처와 주문(발주) 정보를 받는 방법. 담당자 연락처는 관리자만 본다. */
@Entity
@Table(name = "supplier")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Supplier extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 100)
	private String companyName;

	@Column(nullable = false, length = 50)
	private String contactName;

	@Column(nullable = false, length = 30)
	private String contactPhone;

	@Column(nullable = false, length = 100)
	private String contactEmail;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private SupplierOrderChannel orderChannel;

	// 주문 수신 방식이 EMAIL일 때만 있다.
	@Column(length = 100)
	private String orderEmail;

	// 주문 수신 방식이 FAX일 때만 있다.
	@Column(length = 30)
	private String orderFax;

	// 없으면 빈 문자열
	@Column(nullable = false, length = 200)
	private String address;

	// 없으면 빈 문자열
	@Column(nullable = false, length = 1000)
	private String memo;

	// 발주 수집 마감 기한(일, 1~14). 수집 대상 라인 중 가장 이른 주문 시각부터 이 기간이 지나면 수집 창이 닫힌다(발주 관리).
	@ColumnDefault("2")
	@Column(name = "order_deadline_days", nullable = false)
	private int orderDeadlineDays = DEFAULT_ORDER_DEADLINE_DAYS;

	// 수집 창이 닫히면 자동 발주 대상(auto_target)으로 표시할지. 서버가 실제로 발주를 보내지는 않는다.
	@ColumnDefault("false")
	@Column(name = "auto_order_enabled", nullable = false)
	private boolean autoOrderEnabled;

	/** 발주처에 기한 값을 주지 않았을 때의 마감 기한(일). 웹 발주 관리 화면과 같은 값이다. */
	public static final int DEFAULT_ORDER_DEADLINE_DAYS = 2;
	public static final int MIN_ORDER_DEADLINE_DAYS = 1;
	public static final int MAX_ORDER_DEADLINE_DAYS = 14;

	public static Supplier create(Fields fields) {
		Supplier supplier = new Supplier();
		supplier.change(fields);
		return supplier;
	}

	/** 전체 수정 */
	public void change(Fields fields) {
		this.companyName = fields.companyName();
		this.contactName = fields.contactName();
		this.contactPhone = fields.contactPhone();
		this.contactEmail = fields.contactEmail();
		this.orderChannel = fields.orderChannel();
		this.orderEmail = fields.orderChannel() == SupplierOrderChannel.EMAIL ? fields.orderEmail() : null;
		this.orderFax = fields.orderChannel() == SupplierOrderChannel.FAX ? fields.orderFax() : null;
		this.address = fields.address();
		this.memo = fields.memo();
		// 발주 설정은 보낸 때만 바꾼다. 이 값을 모르는 이전 화면이 저장해도 설정이 기본값으로 돌아가지 않는다.
		if (fields.orderDeadlineDays() != null) {
			this.orderDeadlineDays = fields.orderDeadlineDays();
		}
		if (fields.autoOrderEnabled() != null) {
			this.autoOrderEnabled = fields.autoOrderEnabled();
		}
	}

	/**
	 * @param orderDeadlineDays 발주 수집 마감 기한(일). null이면 그대로(새 발주처는 2일)
	 * @param autoOrderEnabled  자동 발주 대상 표시. null이면 그대로(새 발주처는 false)
	 */
	public record Fields(String companyName, String contactName, String contactPhone, String contactEmail,
			SupplierOrderChannel orderChannel, String orderEmail, String orderFax, String address, String memo,
			Integer orderDeadlineDays, Boolean autoOrderEnabled) {
	}
}
