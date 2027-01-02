package com.example.shopping.domain.product.entity;

import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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

	// 한 줄 주소(호환용). 없으면 빈 문자열이고, 그때 화면에는 나눈 주소를 이어 보여 준다(getFullAddress).
	@Column(nullable = false, length = 200)
	private String address;

	// 나눈 주소(#313). 나눠 저장하지 않은 기존 발주처는 모두 null이고 address만 있다.
	@Column(length = 10)
	private String postalCode;

	@Column(length = 200)
	private String address1;

	@Column(length = 200)
	private String address2;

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
		changeAddress(fields);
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
	 * 나눈 주소를 보냈으면 보낸 칸만 바꾸고, 한 줄 주소는 함께 보낸 값을 쓴다. 한 줄 주소를 보내지 않았으면 비워 나눈 주소를 이어 보여 주되,
	 * 나눈 주소가 모두 비어 있으면(아직 나눠 적지 않은 기존 발주처) 저장된 한 줄 주소를 지우지 않는다.
	 * 나눈 주소를 모르는 이전 화면이 한 줄 주소만 바꿔 보냈으면 나눈 주소는 더 맞지 않으므로 비운다.
	 */
	private void changeAddress(Fields fields) {
		if (fields.postalCode() != null || fields.address1() != null || fields.address2() != null) {
			// 저장된 한 줄 주소가 없어 서버가 이어 준 값을 화면이 그대로 돌려보냈으면 보내지 않은 것으로 본다.
			boolean echoed = this.address != null && this.address.isEmpty() && getFullAddress().equals(fields.address());
			this.postalCode = changed(this.postalCode, fields.postalCode());
			this.address1 = changed(this.address1, fields.address1());
			this.address2 = changed(this.address2, fields.address2());
			boolean split = postalCode != null || address1 != null || address2 != null;
			if (fields.address() != null && !echoed) {
				this.address = fields.address();
			} else if (split || this.address == null) {
				this.address = "";
			}
			return;
		}
		String line = fields.address() == null ? "" : fields.address();
		if (this.address != null && line.equals(getFullAddress())) {
			return;
		}
		this.postalCode = null;
		this.address1 = null;
		this.address2 = null;
		this.address = line;
	}

	private static String changed(String current, String value) {
		return value == null ? current : value.isEmpty() ? null : value;
	}

	/** 한 줄 주소. 따로 저장하지 않았으면 기본 주소와 상세 주소를 잇는다. */
	public String getFullAddress() {
		if (!address.isEmpty()) {
			return address;
		}
		return Stream.of(address1, address2).filter(Objects::nonNull).collect(Collectors.joining(" "));
	}

	/**
	 * @param orderDeadlineDays 발주 수집 마감 기한(일). null이면 그대로(새 발주처는 2일)
	 * @param autoOrderEnabled  자동 발주 대상 표시. null이면 그대로(새 발주처는 false)
	 * @param address           한 줄 주소. 보내지 않았으면 null
	 * @param postalCode        우편번호. null이면 그대로, 빈 문자열이면 지운다(address1·address2도 같다).
	 */
	public record Fields(String companyName, String contactName, String contactPhone, String contactEmail,
			SupplierOrderChannel orderChannel, String orderEmail, String orderFax, String address, String memo,
			Integer orderDeadlineDays, Boolean autoOrderEnabled, String postalCode, String address1,
			String address2) {
	}
}
