package com.example.shopping.domain.purchaseorder.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.product.repository.SupplierRepository;
import com.example.shopping.domain.purchaseorder.dto.request.PurchaseOrderMarkSentRequest;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderGroupResponse;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderMarkSentResponse;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderMarkSentResponse.SentLine;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderMarkSentResponse.SkipReason;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderMarkSentResponse.SkippedLine;
import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryStatus;
import com.example.shopping.domain.purchaseorder.entity.PurchaseOrderStatus;
import com.example.shopping.domain.purchaseorder.entity.PurchaseStage;
import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 발주 관리(1-1). 결제가 끝난 주문의 품목을 발주처별로 모아 보여 주고, 발주를 보낸 라인을 기록한다.
 * 서버가 보내는 일은 PurchaseOrderDispatcher가 맡는다(#314). 여기서는 관리자가 직접 보낸 발주를 기록하며, 한 번 기록한 라인은 다시 기록하지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminPurchaseOrderService {

	private final PurchaseOrderLineRepository lineRepository;
	private final SupplierRepository supplierRepository;

	/**
	 * 발주처별 수집 묶음. 발주처 목록 순서(최근 등록 순)이고 미지정 묶음이 마지막이다.
	 * 라인 번호와 수집 창은 주문·발주처의 모든 라인으로 정하므로, 모두 읽은 뒤에 조건에 맞는 라인만 고른다.
	 */
	public List<PurchaseOrderGroupResponse> collection(PurchaseOrderFilter filter) {
		List<PurchaseOrderGrouping.SupplierInfo> suppliers = supplierRepository.findAllByOrderByIdDesc().stream()
				.map(s -> new PurchaseOrderGrouping.SupplierInfo(s.getId(), s.getCompanyName(),
						s.getOrderDeadlineDays()))
				.toList();
		List<PurchaseOrderGrouping.Line> lines = PurchaseOrderGrouping
				.index(lineRepository.findLinesByOrderStatus(PurchaseOrderStatus.ORDER_STATUSES))
				.values().stream()
				.filter(Objects::nonNull)
				.toList();
		return PurchaseOrderGrouping.group(suppliers, lines, LocalDateTime.now(), filter);
	}

	/**
	 * 수집 대상(waiting) 라인만 보낸 것으로 기록한다. 이미 보낸 라인은 ALREADY_SENT로 건너뛰므로 같은 요청을 다시 보내도 두 번 기록하지 않는다.
	 * 기록은 "아직 보내지 않은 품목만" 조건으로 갱신해, 같은 라인에 동시에 들어온 요청 중 하나만 기록한다.
	 */
	@Transactional
	public PurchaseOrderMarkSentResponse markSent(PurchaseOrderMarkSentRequest request) {
		Long supplierId = request.supplierId();
		if (supplierId != null && !supplierRepository.existsById(supplierId)) {
			throw new BusinessException(ErrorCode.SUPPLIER_NOT_FOUND);
		}
		Set<Long> orderIds = request.lineKeys().stream()
				.map(PurchaseOrderMarkSentRequest.LineKey::orderId)
				.collect(Collectors.toSet());
		// 서버가 같은 라인을 보내기 시작하는 것과 겹치지 않게 주문을 먼저 잠근다.
		lineRepository.lockOrders(orderIds);
		Map<String, PurchaseOrderGrouping.Line> lines = PurchaseOrderGrouping
				.index(lineRepository.findLinesByOrderIds(orderIds));
		LocalDateTime sentAt = LocalDateTime.now();
		List<SentLine> updated = new ArrayList<>();
		List<SkippedLine> skipped = new ArrayList<>();
		for (PurchaseOrderMarkSentRequest.LineKey key : request.lineKeys()) {
			String lineKey = PurchaseOrderGrouping.key(key.orderId(), key.lineIndex());
			SkipReason reason;
			if (!lines.containsKey(lineKey)) {
				reason = SkipReason.NOT_FOUND;
			} else {
				reason = skipReason(lines.get(lineKey), supplierId);
				if (reason == null && lineRepository.markSent(lines.get(lineKey).itemId(), sentAt) == 0) {
					// 같은 요청에 같은 키가 두 번 있거나 다른 요청이 먼저 기록했다.
					reason = SkipReason.ALREADY_SENT;
				}
			}
			if (reason == null) {
				updated.add(new SentLine(key.orderId(), key.lineIndex()));
			} else {
				skipped.add(new SkippedLine(key.orderId(), key.lineIndex(), reason));
			}
		}
		return new PurchaseOrderMarkSentResponse(updated.size(), skipped.size(),
				updated.isEmpty() ? null : PurchaseOrderGrouping.offset(sentAt), updated, skipped);
	}

	/** 기록할 수 있으면 null */
	private static SkipReason skipReason(PurchaseOrderGrouping.Line line, Long supplierId) {
		if (line == null) {
			// 발주 관리 대상이 아닌 주문(결제 전·취소 처리 중·취소·만료)이거나 취소한 품목
			return SkipReason.NOT_WAITING;
		}
		if (line.sentAt() != null) {
			return SkipReason.ALREADY_SENT;
		}
		if (line.stage() != PurchaseStage.WAITING || line.delivery().status() == PurchaseDeliveryStatus.SENDING) {
			// 서버가 지금 보내는 중인 라인은 결과가 나온 뒤에 기록한다.
			return SkipReason.NOT_WAITING;
		}
		if (line.supplierId() == null) {
			return SkipReason.SUPPLIER_UNASSIGNED;
		}
		if (supplierId != null && !supplierId.equals(line.supplierId())) {
			return SkipReason.SUPPLIER_MISMATCH;
		}
		return null;
	}
}
