package com.example.shopping.domain.purchaseorder.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;

import org.springframework.util.StringUtils;

import com.example.shopping.domain.purchaseorder.entity.PurchaseOrderStatus;
import com.example.shopping.domain.purchaseorder.entity.PurchaseStage;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

/**
 * 발주 목록 조회 조건(#313). 없는 조건은 null이고, 있는 조건은 모두 맞아야 한다(AND).
 *
 * @param supplierId    이 발주처만
 * @param stage         이 발주 단계의 라인만
 * @param orderStatus   이 주문 상태의 라인만
 * @param orderedFrom   이 시각부터 주문한 라인(서버 시간대)
 * @param orderedBefore 이 시각 전에 주문한 라인(서버 시간대)
 * @param keyword       주문번호·상품명·옵션명에 들어간 글자(소문자)
 */
public record PurchaseOrderFilter(Long supplierId, PurchaseStage stage, PurchaseOrderStatus orderStatus,
		LocalDateTime orderedFrom, LocalDateTime orderedBefore, String keyword) {

	public static final PurchaseOrderFilter NONE = new PurchaseOrderFilter(null, null, null, null, null, null);

	private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

	/**
	 * 요청 값을 조건으로 바꾼다. 빈 값은 조건이 없는 것으로 본다.
	 *
	 * @param orderedFrom 주문일 시작(한국 날짜, 그날 포함)
	 * @param orderedTo   주문일 끝(한국 날짜, 그날 포함)
	 */
	public static PurchaseOrderFilter of(Long supplierId, String purchaseStage, String orderStatus,
			LocalDate orderedFrom, LocalDate orderedTo, String keyword) {
		return new PurchaseOrderFilter(supplierId,
				StringUtils.hasText(purchaseStage) ? PurchaseStage.fromValue(purchaseStage) : null,
				StringUtils.hasText(orderStatus) ? PurchaseOrderStatus.fromValue(orderStatus) : null,
				orderedFrom == null ? null : startOfDay(checked(orderedFrom)),
				orderedTo == null ? null : startOfDay(checked(orderedTo).plusDays(1)),
				StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : null);
	}

	/** 날짜는 네 자리 연도(YYYY-MM-DD)만 받는다. */
	private static LocalDate checked(LocalDate date) {
		if (date.getYear() < 1 || date.getYear() > 9999) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		return date;
	}

	/** 한국 날짜가 시작하는 시각. 주문 시각은 서버 시간대로 저장하므로 그 시간대로 바꾼다. */
	private static LocalDateTime startOfDay(LocalDate date) {
		return date.atStartOfDay(KOREA).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
	}

	/** 라인을 고르는 조건이 있는지. 발주처만 고른 조회는 라인이 없는 묶음도 그대로 보여 준다. */
	boolean selectsLines() {
		return stage != null || orderStatus != null || orderedFrom != null || orderedBefore != null || keyword != null;
	}

	boolean matchesSupplier(Long groupSupplierId) {
		return supplierId == null || supplierId.equals(groupSupplierId);
	}

	boolean matches(PurchaseOrderGrouping.Line line) {
		return (stage == null || line.stage() == stage)
				&& (orderStatus == null || line.orderStatus() == orderStatus)
				&& (orderedFrom == null || !line.orderedAt().isBefore(orderedFrom))
				&& (orderedBefore == null || line.orderedAt().isBefore(orderedBefore))
				&& (keyword == null || contains(line.orderNumber()) || contains(line.productName())
						|| contains(line.optionName()));
	}

	private boolean contains(String value) {
		return value != null && value.toLowerCase(Locale.ROOT).contains(keyword);
	}
}
