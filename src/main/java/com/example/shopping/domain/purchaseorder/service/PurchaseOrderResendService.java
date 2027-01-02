package com.example.shopping.domain.purchaseorder.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.example.shopping.domain.product.repository.SupplierRepository;
import com.example.shopping.domain.purchaseorder.dto.request.PurchaseOrderMarkSentRequest.LineKey;
import com.example.shopping.domain.purchaseorder.dto.request.PurchaseOrderResendRequest;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderResendResponse;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderResendResponse.AttemptedLine;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderResendResponse.ResendSkipReason;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderResendResponse.SkippedLine;
import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRepository;
import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow;
import com.example.shopping.domain.purchaseorder.service.PurchaseOrderDeliveryStore.Mode;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 보내지 못한 발주를 관리자가 다시 보낸다(#314). 라인을 맡는 규칙은 자동 전송과 같아(PurchaseOrderDeliveryStore),
 * 같은 요청이 겹치거나 자동 전송과 겹쳐도 한 번만 나간다. 메일을 보내는 동안 DB 트랜잭션을 잡지 않는다.
 */
@Service
@RequiredArgsConstructor
public class PurchaseOrderResendService {

	private final PurchaseOrderLineRepository lineRepository;
	private final SupplierRepository supplierRepository;
	private final PurchaseOrderDispatcher dispatcher;

	public PurchaseOrderResendResponse resend(PurchaseOrderResendRequest request) {
		if (!supplierRepository.existsById(request.supplierId())) {
			throw new BusinessException(ErrorCode.SUPPLIER_NOT_FOUND);
		}
		Set<LineKey> keys = new LinkedHashSet<>(request.lineKeys());
		Map<LineKey, PurchaseOrderLineRow> rows = rows(keys);
		List<PurchaseOrderLineRow> found = keys.stream().filter(rows::containsKey).map(rows::get).toList();
		if (found.isEmpty()) {
			List<SkippedLine> skipped = keys.stream()
					.map(key -> new SkippedLine(key.orderId(), key.lineIndex(), ResendSkipReason.NOT_FOUND))
					.toList();
			return new PurchaseOrderResendResponse(null, null, null, null, 0, skipped.size(), List.of(), skipped);
		}
		PurchaseOrderDispatcher.Outcome outcome = dispatcher.send(request.supplierId(), found,
				Boolean.TRUE.equals(request.confirmedNotReceived()) ? Mode.RESEND_CONFIRMED : Mode.RESEND);
		List<AttemptedLine> attempted = new ArrayList<>();
		List<SkippedLine> skipped = new ArrayList<>();
		for (LineKey key : keys) {
			ResendSkipReason reason = rows.containsKey(key) ? outcome.claim().skipped().get(rows.get(key).itemId())
					: ResendSkipReason.NOT_FOUND;
			if (reason == null) {
				attempted.add(new AttemptedLine(key.orderId(), key.lineIndex()));
			} else {
				skipped.add(new SkippedLine(key.orderId(), key.lineIndex(), reason));
			}
		}
		return new PurchaseOrderResendResponse(outcome.status(), outcome.failure(), outcome.claim().deliveryNo(),
				PurchaseOrderGrouping.offset(outcome.sentAt()), attempted.size(), skipped.size(), attempted, skipped);
	}

	/** 라인 번호는 주문 안의 품목 순서라, 주문의 품목을 모두 읽어 센다. 없는 라인은 들어 있지 않다. */
	private Map<LineKey, PurchaseOrderLineRow> rows(Set<LineKey> keys) {
		Map<LineKey, PurchaseOrderLineRow> rows = new LinkedHashMap<>();
		Map<Long, List<PurchaseOrderLineRow>> byOrder = lineRepository
				.findLinesByOrderIds(keys.stream().map(LineKey::orderId).collect(Collectors.toSet())).stream()
				.collect(Collectors.groupingBy(PurchaseOrderLineRow::orderId));
		byOrder.forEach((orderId, lines) -> {
			for (int i = 0; i < lines.size(); i++) {
				rows.put(new LineKey(orderId, i), lines.get(i));
			}
		});
		return rows;
	}
}
