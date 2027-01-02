package com.example.shopping.domain.purchaseorder.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderGroupResponse;
import com.example.shopping.domain.purchaseorder.entity.PurchaseOrderStatus;
import com.example.shopping.domain.purchaseorder.entity.PurchaseWindowState;

/** 발주처별 수집 창 계산(1-1). 웹 supplier-order-grouping.ts와 같은 규칙인지 본다. */
class PurchaseOrderGroupingTest {

	private static final LocalDateTime ORDERED = LocalDateTime.of(2026, 12, 1, 10, 0);
	private static final PurchaseOrderGrouping.SupplierInfo FIRST = new PurchaseOrderGrouping.SupplierInfo(1L, "가", 2);
	private static final PurchaseOrderGrouping.SupplierInfo SECOND = new PurchaseOrderGrouping.SupplierInfo(2L, "나", 3);

	@Test
	void 마감_시각_직전까지는_waiting이고_마감_시각부터는_auto_target이다() {
		List<PurchaseOrderGrouping.Line> lines = List.of(line(10L, 0, "A", ORDERED, PurchaseOrderStatus.PAID, null, 1L),
				line(11L, 0, "B", ORDERED, PurchaseOrderStatus.PREPARING, null, 2L));
		LocalDateTime closesAt = ORDERED.plusHours(48);

		List<PurchaseOrderGroupResponse> before = PurchaseOrderGrouping.group(List.of(FIRST, SECOND), lines,
				closesAt.minusNanos(1_000));
		assertThat(before).extracting(PurchaseOrderGroupResponse::windowState)
				.containsExactly(PurchaseWindowState.WAITING, PurchaseWindowState.WAITING);

		List<PurchaseOrderGroupResponse> at = PurchaseOrderGrouping.group(List.of(FIRST, SECOND), lines, closesAt);
		assertThat(at).extracting(PurchaseOrderGroupResponse::windowState)
				.containsExactly(PurchaseWindowState.AUTO_TARGET, PurchaseWindowState.WAITING);
		assertThat(at).extracting(PurchaseOrderGroupResponse::autoOrderEnabled).containsOnly(true);
		assertThat(at.get(0).windowClosesAt().toLocalDateTime()).isEqualTo(closesAt);
	}

	@Test
	void 수집_창_시작은_가장_이른_수집_대상_라인이고_보낸_라인과_배송_라인은_세지_않는다() {
		List<PurchaseOrderGrouping.Line> lines = List.of(
				line(1L, 0, "OLD-SENT", ORDERED.minusDays(5), PurchaseOrderStatus.PAID, ORDERED, 1L),
				line(2L, 0, "OLD-SHIP", ORDERED.minusDays(4), PurchaseOrderStatus.SHIPPING, null, 1L),
				line(3L, 1, "NEW", ORDERED, PurchaseOrderStatus.PAID, null, 1L),
				line(3L, 0, "NEW", ORDERED, PurchaseOrderStatus.PAID, null, 1L));

		PurchaseOrderGroupResponse group = PurchaseOrderGrouping.group(List.of(FIRST), lines, ORDERED).get(0);

		assertThat(group.windowStartedAt().toLocalDateTime()).isEqualTo(ORDERED);
		// 주문 시각·주문번호·라인 번호 순
		assertThat(group.lines()).extracting(line -> line.orderNumber() + "#" + line.lineIndex())
				.containsExactly("OLD-SENT#0", "OLD-SHIP#0", "NEW#0", "NEW#1");
	}

	@Test
	void 수집_대상이_없으면_empty이고_미지정_묶음은_라인이_있을_때만_마지막에_붙는다() {
		List<PurchaseOrderGrouping.Line> sentOnly = List.of(
				line(1L, 0, "S", ORDERED, PurchaseOrderStatus.PAID, ORDERED, 1L));
		List<PurchaseOrderGroupResponse> groups = PurchaseOrderGrouping.group(List.of(FIRST), sentOnly, ORDERED);
		assertThat(groups).singleElement().satisfies(group -> {
			assertThat(group.windowState()).isEqualTo(PurchaseWindowState.EMPTY);
			assertThat(group.windowStartedAt()).isNull();
			assertThat(group.windowClosesAt()).isNull();
		});

		// 목록에 없는 발주처의 라인도 미지정 묶음으로 간다. 미지정 묶음은 마감이 없어 waiting이다.
		List<PurchaseOrderGrouping.Line> unknown = List.of(
				line(2L, 0, "U", ORDERED.minusDays(30), PurchaseOrderStatus.PAID, null, 99L));
		PurchaseOrderGroupResponse unassigned = PurchaseOrderGrouping.group(List.of(FIRST), unknown, ORDERED).get(1);
		assertThat(unassigned.supplierId()).isNull();
		assertThat(unassigned.supplierName()).isEqualTo("발주처 미지정");
		assertThat(unassigned.orderDeadlineDays()).isNull();
		assertThat(unassigned.windowClosesAt()).isNull();
		assertThat(unassigned.windowState()).isEqualTo(PurchaseWindowState.WAITING);
	}

	private static PurchaseOrderGrouping.Line line(Long orderId, int lineIndex, String orderNumber,
			LocalDateTime orderedAt, PurchaseOrderStatus status, LocalDateTime sentAt, Long supplierId) {
		return new PurchaseOrderGrouping.Line(orderId * 100 + lineIndex, orderId, lineIndex, orderNumber, orderedAt,
				"상품", "옵션", 1, status, sentAt, supplierId, PurchaseOrderGrouping.Delivery.NONE);
	}
}
