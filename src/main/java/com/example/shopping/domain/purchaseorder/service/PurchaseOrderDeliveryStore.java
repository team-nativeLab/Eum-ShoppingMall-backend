package com.example.shopping.domain.purchaseorder.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.example.shopping.domain.order.entity.OrderItemStatus;
import com.example.shopping.domain.product.entity.Supplier;
import com.example.shopping.domain.product.entity.SupplierOrderChannel;
import com.example.shopping.domain.product.repository.SupplierRepository;
import com.example.shopping.domain.purchaseorder.dto.response.PurchaseOrderResendResponse.ResendSkipReason;
import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryFailure;
import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryStatus;
import com.example.shopping.domain.purchaseorder.entity.PurchaseOrderDelivery;
import com.example.shopping.domain.purchaseorder.entity.PurchaseOrderStatus;
import com.example.shopping.domain.purchaseorder.entity.PurchaseStage;
import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderDeliveryRepository;
import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRepository;
import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow;
import com.example.shopping.domain.purchaseorder.sender.FaxSender;
import com.example.shopping.global.mail.EmailSender;

import lombok.RequiredArgsConstructor;

/**
 * 발주 전송의 상태를 저장한다(#314). 한 라인이 두 번 가지 않게 하는 규칙이 여기 있다.
 * <ol>
 * <li>보내기 전에 주문을 잠그고 상태를 다시 읽어, 그사이 취소됐거나 이미 보낸 라인을 뺀다.</li>
 * <li>남은 라인을 SENDING으로 저장하고 커밋한 뒤에만 실제로 보낸다. 동시에 들어온 다른 전송은 SENDING을 보고 건너뛴다.</li>
 * <li>보낸 것이 확인된 라인만 sentAt을 기록한다. 결과를 모르면 UNKNOWN으로 두고 스스로 다시 보내지 않는다.</li>
 * </ol>
 * 메일·팩스를 보내는 동안 DB 트랜잭션을 잡지 않도록 메서드마다 짧은 트랜잭션으로 끝낸다.
 */
@Component
@RequiredArgsConstructor
class PurchaseOrderDeliveryStore {

	private final PurchaseOrderLineRepository lineRepository;
	private final PurchaseOrderDeliveryRepository deliveryRepository;
	private final SupplierRepository supplierRepository;
	private final EmailSender emailSender;
	private final FaxSender faxSender;

	/** 누가 보내는지. 자동 전송은 결과를 모르는 라인을 보내지 않고, 관리자는 확인했다고 알린 때만 다시 보낸다. */
	enum Mode {
		AUTO, RESEND, RESEND_CONFIRMED
	}

	/**
	 * 보내기로 맡은 라인
	 *
	 * @param deliveryNo 발주번호. 보낼 라인이 없거나 막혔으면 null
	 * @param channel    보낼 방법
	 * @param address    받는 이메일이나 팩스 번호
	 * @param lines      보낼 라인. 막혔으면 보내려던 라인
	 * @param blocked    보내 보기 전에 막힌 이유. 보낼 수 있으면 null
	 * @param newBlocked 이번에 새로 막힌 라인 수
	 * @param skipped    뺀 라인(품목 ID)과 이유
	 */
	record Claim(String deliveryNo, String supplierName, SupplierOrderChannel channel, String address,
			List<PurchaseOrderLineRow> lines, PurchaseDeliveryFailure blocked, int newBlocked,
			Map<Long, ResendSkipReason> skipped) {

		boolean sendable() {
			return deliveryNo != null;
		}
	}

	/**
	 * 보낼 라인을 맡는다. 이 메서드가 끝나 커밋된 뒤에 보내야 한다.
	 *
	 * @param orderIds 품목이 속한 주문. 다른 것을 읽기 전에 잠가야 잠근 뒤의 최신 상태를 읽는다.
	 */
	@Transactional
	public Claim claim(Long supplierId, Collection<Long> itemIds, Collection<Long> orderIds, Mode mode,
			LocalDateTime now) {
		lineRepository.lockOrders(orderIds);
		Supplier supplier = supplierRepository.findById(supplierId).orElse(null);
		List<PurchaseOrderLineRow> lines = new ArrayList<>();
		Map<Long, ResendSkipReason> skipped = new LinkedHashMap<>();
		for (PurchaseOrderLineRow line : lineRepository.findLinesByItemIds(itemIds)) {
			ResendSkipReason reason = skipReason(line, supplierId, mode);
			if (reason == null) {
				lines.add(line);
			} else {
				skipped.put(line.itemId(), reason);
			}
		}
		if (supplier == null || lines.isEmpty()) {
			return new Claim(null, null, null, null, List.of(), null, 0, skipped);
		}
		Map<Long, PurchaseOrderDelivery> deliveries = deliveries(lines);
		PurchaseDeliveryFailure blocked = blockedReason(supplier);
		if (blocked != null) {
			int newBlocked = 0;
			for (PurchaseOrderDelivery delivery : deliveries.values()) {
				if (delivery.getFailureReason() != blocked) {
					delivery.block(blocked);
					newBlocked++;
				}
			}
			deliveryRepository.saveAll(deliveries.values());
			return new Claim(null, supplier.getCompanyName(), supplier.getOrderChannel(), null, lines, blocked,
					newBlocked, skipped);
		}
		String deliveryNo = newDeliveryNo(now);
		deliveries.values().forEach(delivery -> delivery.start(deliveryNo, now));
		deliveryRepository.saveAll(deliveries.values());
		return new Claim(deliveryNo, supplier.getCompanyName(), supplier.getOrderChannel(), address(supplier), lines,
				null, 0, skipped);
	}

	/** 보낸 라인에 sentAt을 기록한다. */
	@Transactional
	public void succeed(String deliveryNo, LocalDateTime sentAt) {
		List<PurchaseOrderDelivery> sending = deliveryRepository.findSending(deliveryNo);
		List<Long> itemIds = sending.stream().map(PurchaseOrderDelivery::getOrderItemId).toList();
		sending.forEach(PurchaseOrderDelivery::succeed);
		deliveryRepository.saveAllAndFlush(sending);
		itemIds.forEach(itemId -> lineRepository.markSent(itemId, sentAt));
	}

	@Transactional
	public void fail(String deliveryNo, PurchaseDeliveryFailure reason) {
		List<PurchaseOrderDelivery> sending = deliveryRepository.findSending(deliveryNo);
		sending.forEach(delivery -> delivery.fail(reason));
		deliveryRepository.saveAll(sending);
	}

	/** 보내는 중에 서버가 꺼져 멈춘 라인을 결과 확인 필요로 바꾼다. */
	@Transactional
	public int expire(LocalDateTime startedBefore) {
		return deliveryRepository.expireSending(startedBefore);
	}

	private Map<Long, PurchaseOrderDelivery> deliveries(List<PurchaseOrderLineRow> lines) {
		List<Long> itemIds = lines.stream().map(PurchaseOrderLineRow::itemId).toList();
		Map<Long, PurchaseOrderDelivery> deliveries = deliveryRepository.findAllById(itemIds).stream()
				.collect(Collectors.toMap(PurchaseOrderDelivery::getOrderItemId, Function.identity()));
		itemIds.forEach(itemId -> deliveries.computeIfAbsent(itemId, PurchaseOrderDelivery::of));
		return deliveries;
	}

	/** 보낼 수 있으면 null */
	private static ResendSkipReason skipReason(PurchaseOrderLineRow line, Long supplierId, Mode mode) {
		PurchaseOrderStatus status = PurchaseOrderStatus.of(line.orderStatus());
		if (status == null || line.itemStatus() == OrderItemStatus.CANCELED) {
			return ResendSkipReason.NOT_WAITING;
		}
		if (line.sentAt() != null || line.deliveryStatus() == PurchaseDeliveryStatus.SENT) {
			return ResendSkipReason.ALREADY_SENT;
		}
		if (PurchaseStage.of(line.orderStatus(), false) != PurchaseStage.WAITING) {
			return ResendSkipReason.NOT_WAITING;
		}
		if (line.supplierId() == null) {
			return ResendSkipReason.SUPPLIER_UNASSIGNED;
		}
		if (!line.supplierId().equals(supplierId)) {
			return ResendSkipReason.SUPPLIER_MISMATCH;
		}
		if (line.deliveryStatus() == null) {
			return mode == Mode.AUTO ? null : ResendSkipReason.NOT_FAILED;
		}
		return switch (line.deliveryStatus()) {
			case FAILED -> null;
			case SENDING -> ResendSkipReason.IN_PROGRESS;
			case UNKNOWN -> mode == Mode.RESEND_CONFIRMED ? null : ResendSkipReason.CONFIRMATION_REQUIRED;
			case SENT -> ResendSkipReason.ALREADY_SENT;
		};
	}

	/** 보낼 수 있으면 null */
	private PurchaseDeliveryFailure blockedReason(Supplier supplier) {
		if (!StringUtils.hasText(address(supplier))) {
			return PurchaseDeliveryFailure.ORDER_CONTACT_MISSING;
		}
		return switch (supplier.getOrderChannel()) {
			case EMAIL -> emailSender.isConfigured() ? null : PurchaseDeliveryFailure.EMAIL_NOT_CONFIGURED;
			case FAX -> faxSender.isConfigured() ? null : PurchaseDeliveryFailure.FAX_NOT_CONFIGURED;
		};
	}

	private static String address(Supplier supplier) {
		return supplier.getOrderChannel() == SupplierOrderChannel.EMAIL ? supplier.getOrderEmail()
				: supplier.getOrderFax();
	}

	/** 발주처와 통화할 때 부를 수 있게 짧은 번호를 만든다(예: PO-20270102-3F9A1C7B). */
	private static String newDeliveryNo(LocalDateTime now) {
		return "PO-" + now.format(DateTimeFormatter.BASIC_ISO_DATE) + "-"
				+ UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
	}
}
