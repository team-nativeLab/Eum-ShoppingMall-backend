package com.example.shopping.domain.purchaseorder.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.example.shopping.domain.product.entity.Supplier;
import com.example.shopping.domain.product.entity.SupplierOrderChannel;
import com.example.shopping.domain.product.repository.SupplierRepository;
import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryFailure;
import com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryStatus;
import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRepository;
import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow;
import com.example.shopping.domain.purchaseorder.sender.FaxSender;
import com.example.shopping.domain.purchaseorder.service.PurchaseOrderDeliveryStore.Claim;
import com.example.shopping.domain.purchaseorder.service.PurchaseOrderDeliveryStore.Mode;
import com.example.shopping.global.mail.EmailSender;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 발주처에 발주서를 보낸다(#314). 받는 이메일·팩스 번호와 상품은 로그에 남기지 않고 발주번호와 건수만 남긴다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class PurchaseOrderDispatcher {

	/** 한 발주서에 담는 라인 수. 재전송 요청의 상한과 같다. */
	static final int MAX_LINES = 500;
	/** 이 시간이 지나도 SENDING이면 보내다 멈춘 것으로 본다. 메일·팩스 한 건의 상한 시간보다 훨씬 길다. */
	static final Duration STUCK_AFTER = Duration.ofMinutes(15);

	private final PurchaseOrderDeliveryStore store;
	private final PurchaseOrderLineRepository lineRepository;
	private final SupplierRepository supplierRepository;
	private final EmailSender emailSender;
	private final FaxSender faxSender;

	@Value("${app.mail.service-name}")
	private String serviceName;

	/**
	 * 한 번 보낸 결과
	 *
	 * @param status  SENT, FAILED, UNKNOWN. 보낼 라인이 없었으면 null
	 * @param failure 보내지 못한 이유. 보냈거나 보낼 라인이 없었으면 null
	 * @param sentAt  보낸 시각. 보내지 못했으면 null
	 */
	record Outcome(Claim claim, PurchaseDeliveryStatus status, PurchaseDeliveryFailure failure, LocalDateTime sentAt) {
	}

	/** 자동 전송 결과(라인 수). 이미 알린 설정 누락은 실패로 다시 세지 않는다. */
	record Summary(int sent, int failed) {
	}

	/**
	 * 마감이 지난 발주처마다 모인 라인을 보낸다.
	 *
	 * @param stop true를 돌려주면 다음 발주서를 보내지 않고 끝낸다.
	 */
	Summary sendDue(LocalDateTime now, BooleanSupplier stop) {
		int sent = 0;
		int failed = store.expire(now.minus(STUCK_AFTER));
		Map<Long, List<PurchaseOrderLineRow>> bySupplier = lineRepository.findWaitingLines().stream()
				.collect(Collectors.groupingBy(PurchaseOrderLineRow::supplierId, LinkedHashMap::new, Collectors.toList()));
		Map<Long, Integer> deadlineDays = supplierRepository.findAllById(bySupplier.keySet()).stream()
				.collect(Collectors.toMap(Supplier::getId, Supplier::getOrderDeadlineDays));
		for (Map.Entry<Long, List<PurchaseOrderLineRow>> entry : bySupplier.entrySet()) {
			Integer days = deadlineDays.get(entry.getKey());
			if (days == null) {
				continue;
			}
			for (List<PurchaseOrderLineRow> lines : chunks(PurchaseAutoSendPolicy.due(entry.getValue(), days, now))) {
				if (stop.getAsBoolean()) {
					return new Summary(sent, failed);
				}
				try {
					Outcome outcome = send(entry.getKey(), lines, Mode.AUTO);
					if (outcome.status() == PurchaseDeliveryStatus.SENT) {
						sent += outcome.claim().lines().size();
					} else if (outcome.claim().blocked() != null) {
						failed += outcome.claim().newBlocked();
					} else if (outcome.status() != null) {
						failed += outcome.claim().lines().size();
					}
				} catch (RuntimeException e) {
					// 한 발주처의 저장 실패가 다른 발주처의 발주를 막지 않게 한다. 보낸 뒤였다면 SENDING으로 남아 다시 보내지 않는다.
					failed += lines.size();
					log.error("발주처 {} 자동 발주 처리 실패", entry.getKey(), e);
				}
			}
		}
		return new Summary(sent, failed);
	}

	/** 한 발주처의 라인을 발주서 한 장으로 보낸다. 그사이 취소됐거나 이미 보낸 라인은 뺀다. */
	Outcome send(Long supplierId, List<PurchaseOrderLineRow> lines, Mode mode) {
		LocalDateTime now = LocalDateTime.now();
		Claim claim = store.claim(supplierId, lines.stream().map(PurchaseOrderLineRow::itemId).toList(),
				lines.stream().map(PurchaseOrderLineRow::orderId).distinct().toList(), mode, now);
		if (claim.blocked() != null) {
			return new Outcome(claim, PurchaseDeliveryStatus.FAILED, claim.blocked(), null);
		}
		if (!claim.sendable()) {
			return new Outcome(claim, null, null, null);
		}
		PurchaseDeliveryFailure failure = deliver(claim, now);
		if (failure != null) {
			store.fail(claim.deliveryNo(), failure);
			return new Outcome(claim, failure == PurchaseDeliveryFailure.RESULT_UNKNOWN ? PurchaseDeliveryStatus.UNKNOWN
					: PurchaseDeliveryStatus.FAILED, failure, null);
		}
		LocalDateTime sentAt = LocalDateTime.now();
		store.succeed(claim.deliveryNo(), sentAt);
		log.info("발주서 {} 전송: {}건", claim.deliveryNo(), claim.lines().size());
		return new Outcome(claim, PurchaseDeliveryStatus.SENT, null, sentAt);
	}

	/** @return 보냈으면 null */
	private PurchaseDeliveryFailure deliver(Claim claim, LocalDateTime now) {
		PurchaseOrderMessage message = PurchaseOrderMessage.of(serviceName, claim.supplierName(), claim.deliveryNo(),
				now, claim.lines());
		boolean rejected;
		try {
			if (claim.channel() == SupplierOrderChannel.EMAIL) {
				emailSender.send(claim.address(), message.title(), message.text());
			} else {
				faxSender.send(claim.address(), message.title(), message.text());
			}
			return null;
		} catch (EmailSender.EmailSendException e) {
			rejected = e.isRejected();
		} catch (FaxSender.FaxSendException e) {
			rejected = e.isRejected();
		} catch (RuntimeException e) {
			rejected = false;
		}
		// 예외에는 받는 주소가 들어 있을 수 있어 남기지 않는다.
		log.warn("발주서 {} 전송 실패({}): {}건", claim.deliveryNo(), rejected ? "거절" : "결과 확인 필요",
				claim.lines().size());
		return rejected ? PurchaseDeliveryFailure.SEND_REJECTED : PurchaseDeliveryFailure.RESULT_UNKNOWN;
	}

	private static List<List<PurchaseOrderLineRow>> chunks(List<PurchaseOrderLineRow> lines) {
		List<List<PurchaseOrderLineRow>> chunks = new ArrayList<>();
		for (int i = 0; i < lines.size(); i += MAX_LINES) {
			chunks.add(lines.subList(i, Math.min(i + MAX_LINES, lines.size())));
		}
		return chunks;
	}
}
