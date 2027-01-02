package com.example.shopping.domain.purchaseorder.service;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.example.shopping.domain.order.entity.OrderItemStatus;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderGroupResponse;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderLineResponse;
import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryFailure;
import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryStatus;
import com.example.shopping.domain.purchaseorder.entity.PurchaseOrderStatus;
import com.example.shopping.domain.purchaseorder.entity.PurchaseStage;
import com.example.shopping.domain.purchaseorder.entity.PurchaseWindowState;
import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow;

/**
 * 주문 품목을 발주처별 수집 묶음으로 나눈다. 입력을 바꾸지 않는 순수 함수이며, 웹 발주 관리(supplier-order-grouping.ts)와 규칙이 같다.
 * <ul>
 * <li>발주처 목록의 모든 발주처마다 묶음을 만든다(수집 대상이 없으면 empty).</li>
 * <li>발주처가 없거나 목록에 없는 발주처의 라인이 하나라도 있으면 마지막에 supplierId null 묶음을 붙인다.</li>
 * <li>수집 창: 수집 대상(waiting) 라인 중 가장 이른 주문 시각 + 기한 × 24시간이 마감이다. now가 마감 이상이면 서버가 보내므로(#314)
 * auto_target이다. 미지정 묶음은 마감이 없어 수집 대상이 있으면 waiting이고 서버가 보내지 않는다.</li>
 * </ul>
 */
public final class PurchaseOrderGrouping {

	public static final String UNASSIGNED_SUPPLIER_NAME = "발주처 미지정";

	private static final Comparator<Line> LINE_ORDER = Comparator.comparing(Line::orderedAt)
			.thenComparing(Line::orderNumber)
			.thenComparingInt(Line::lineIndex);

	private PurchaseOrderGrouping() {
	}

	/**
	 * 발주처 정보
	 *
	 * @param id                발주처 ID
	 * @param name              회사명
	 * @param orderDeadlineDays 수집 마감 기한(일)
	 */
	public record SupplierInfo(Long id, String name, int orderDeadlineDays) {
	}

	/**
	 * 주문 라인 하나(발주 관리 대상 주문의 취소하지 않은 품목)
	 *
	 * @param itemId     주문 품목 ID
	 * @param lineIndex  주문 안의 라인 번호(품목 ID 순, 취소한 품목도 번호를 차지한다)
	 * @param sentAt     발주를 보낸 시각. 보내기 전이면 null
	 * @param supplierId 상품의 발주처 ID. 없으면 null
	 * @param delivery   서버가 발주처에 보낸 상태(#314)
	 */
	public record Line(Long itemId, Long orderId, int lineIndex, String orderNumber, LocalDateTime orderedAt,
			String productName, String optionName, int quantity, PurchaseOrderStatus orderStatus,
			LocalDateTime sentAt, Long supplierId, Delivery delivery) {

		public PurchaseStage stage() {
			return switch (orderStatus) {
				case DELIVERED -> PurchaseStage.DELIVERED;
				case SHIPPING -> PurchaseStage.SHIPPING;
				case PAID, PREPARING -> sentAt == null ? PurchaseStage.WAITING : PurchaseStage.SENT;
			};
		}
	}

	/**
	 * 서버가 발주처에 보낸 상태
	 *
	 * @param status          보내려 한 적이 없으면 null
	 * @param attemptCount    보내 본 횟수
	 * @param lastAttemptedAt 마지막으로 보내 본 시각. 없으면 null
	 * @param failureReason   보내지 못한 이유. 없으면 null
	 * @param deliveryNo      마지막 발주번호. 없으면 null
	 */
	public record Delivery(PurchaseDeliveryStatus status, int attemptCount, LocalDateTime lastAttemptedAt,
			PurchaseDeliveryFailure failureReason, String deliveryNo) {

		public static final Delivery NONE = new Delivery(null, 0, null, null, null);

		static Delivery of(PurchaseOrderLineRow row) {
			return row.deliveryStatus() == null ? NONE
					: new Delivery(row.deliveryStatus(), row.attemptCount(), row.lastAttemptedAt(), row.failureReason(),
							row.deliveryNo());
		}
	}

	/**
	 * 품목 행에 주문별 라인 번호를 매기고, 발주 관리에 보이는 라인(대상 주문 상태이고 취소하지 않은 품목)만 남긴다.
	 *
	 * @param rows 주문 ID·품목 ID 순으로 정렬한 품목 행. 한 주문의 품목이 모두 들어 있어야 라인 번호가 맞다.
	 * @return 라인 키("주문ID:라인번호") → 라인. 대상이 아니거나 취소한 품목은 값이 null이다(키는 있다).
	 */
	public static Map<String, Line> index(List<PurchaseOrderLineRow> rows) {
		Map<String, Line> lines = new LinkedHashMap<>();
		Map<Long, Integer> nextIndex = new HashMap<>();
		for (PurchaseOrderLineRow row : rows) {
			int lineIndex = nextIndex.merge(row.orderId(), 1, Integer::sum) - 1;
			PurchaseOrderStatus status = PurchaseOrderStatus.of(row.orderStatus());
			Line line = status == null || row.itemStatus() == OrderItemStatus.CANCELED ? null
					: new Line(row.itemId(), row.orderId(), lineIndex, row.orderNo(), row.orderedAt(),
							row.productName(), row.optionName(), row.quantity(), status, row.sentAt(),
							row.supplierId(), Delivery.of(row));
			lines.put(key(row.orderId(), lineIndex), line);
		}
		return lines;
	}

	public static String key(Long orderId, int lineIndex) {
		return orderId + ":" + lineIndex;
	}

	/** 조건 없이 모두 묶는다. */
	public static List<PurchaseOrderGroupResponse> group(List<SupplierInfo> suppliers, List<Line> lines,
			LocalDateTime now) {
		return group(suppliers, lines, now, PurchaseOrderFilter.NONE);
	}

	/**
	 * @param suppliers 발주처 목록(묶음 순서 그대로)
	 * @param lines     발주 관리에 보이는 라인
	 * @param now       수집 창 마감을 판정할 현재 시각(서버 시간대)
	 * @param filter    조회 조건(#313). 묶음의 lines만 고르고, 수집 창은 그 발주처의 모든 라인으로 계산해 조건과 상관없이 같다.
	 *                  라인 조건이 있으면 맞는 라인이 없는 묶음은 뺀다.
	 */
	public static List<PurchaseOrderGroupResponse> group(List<SupplierInfo> suppliers, List<Line> lines,
			LocalDateTime now, PurchaseOrderFilter filter) {
		Set<Long> supplierIds = suppliers.stream().map(SupplierInfo::id).collect(Collectors.toSet());
		Map<Long, List<Line>> bySupplier = new HashMap<>();
		List<Line> unassigned = new ArrayList<>();
		for (Line line : lines) {
			if (line.supplierId() == null || !supplierIds.contains(line.supplierId())) {
				unassigned.add(line);
			} else {
				bySupplier.computeIfAbsent(line.supplierId(), id -> new ArrayList<>()).add(line);
			}
		}
		List<PurchaseOrderGroupResponse> groups = new ArrayList<>();
		for (SupplierInfo supplier : suppliers) {
			if (filter.matchesSupplier(supplier.id())) {
				groups.add(group(supplier.id(), supplier.name(), supplier.orderDeadlineDays(), true,
						bySupplier.getOrDefault(supplier.id(), List.of()), now, filter));
			}
		}
		if (!unassigned.isEmpty() && filter.matchesSupplier(null)) {
			groups.add(group(null, UNASSIGNED_SUPPLIER_NAME, null, false, unassigned, now, filter));
		}
		if (filter.selectsLines()) {
			groups.removeIf(group -> group.lines().isEmpty());
		}
		return groups;
	}

	private static PurchaseOrderGroupResponse group(Long supplierId, String supplierName, Integer orderDeadlineDays,
			boolean autoOrderEnabled, List<Line> lines, LocalDateTime now, PurchaseOrderFilter filter) {
		List<Line> sorted = lines.stream().sorted(LINE_ORDER).toList();
		List<PurchaseOrderLineResponse> responses = sorted.stream()
				.filter(filter::matches)
				.map(PurchaseOrderGrouping::response)
				.toList();
		LocalDateTime windowStartedAt = sorted.stream()
				.filter(line -> line.stage() == PurchaseStage.WAITING)
				.map(Line::orderedAt)
				.findFirst()
				.orElse(null);
		if (windowStartedAt == null) {
			return new PurchaseOrderGroupResponse(supplierId, supplierName, orderDeadlineDays, autoOrderEnabled, null,
					null, PurchaseWindowState.EMPTY, responses);
		}
		if (orderDeadlineDays == null) {
			// 마감 기한이 없는 미지정 묶음은 마감을 계산하지 않고, 수집 대상이 있으면 waiting으로 둔다.
			return new PurchaseOrderGroupResponse(supplierId, supplierName, null, autoOrderEnabled,
					offset(windowStartedAt), null, PurchaseWindowState.WAITING, responses);
		}
		LocalDateTime windowClosesAt = windowStartedAt.plusHours(24L * orderDeadlineDays);
		PurchaseWindowState state = now.isBefore(windowClosesAt) ? PurchaseWindowState.WAITING
				: PurchaseWindowState.AUTO_TARGET;
		return new PurchaseOrderGroupResponse(supplierId, supplierName, orderDeadlineDays, autoOrderEnabled,
				offset(windowStartedAt), offset(windowClosesAt), state, responses);
	}

	private static PurchaseOrderLineResponse response(Line line) {
		Delivery delivery = line.delivery();
		// 보내지 못한 라인을 관리자가 직접 발주하고 보냈다고 표시했으면 실패는 해결된 것이다.
		boolean resolved = line.sentAt() != null && delivery.status() != PurchaseDeliveryStatus.SENT;
		return new PurchaseOrderLineResponse(line.orderId(), line.lineIndex(), line.orderNumber(),
				offset(line.orderedAt()), line.productName(), line.optionName(), line.quantity(), line.orderStatus(),
				offset(line.sentAt()), line.stage(), resolved ? null : delivery.status(),
				resolved ? null : delivery.failureReason(), delivery.attemptCount(),
				offset(delivery.lastAttemptedAt()), delivery.deliveryNo());
	}

	/** 저장 시각은 서버 시간대(Asia/Seoul) 기준이다. */
	static OffsetDateTime offset(LocalDateTime time) {
		return time == null ? null : time.atZone(ZoneId.systemDefault()).toOffsetDateTime();
	}
}
