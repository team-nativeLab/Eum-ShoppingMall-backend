package com.example.shopping.domain.claim.service;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.benefit.service.OrderBenefitService;
import com.example.shopping.domain.claim.dto.request.AdminClaimUpdateRequest;
import com.example.shopping.domain.claim.dto.request.ClaimCreateRequest;
import com.example.shopping.domain.claim.dto.response.AdminClaimResponse;
import com.example.shopping.domain.claim.dto.response.ClaimResponse;
import com.example.shopping.domain.claim.entity.ClaimRefundStatus;
import com.example.shopping.domain.claim.entity.ClaimStatus;
import com.example.shopping.domain.claim.entity.ClaimType;
import com.example.shopping.domain.claim.entity.OrderClaim;
import com.example.shopping.domain.claim.entity.OrderClaimItem;
import com.example.shopping.domain.claim.repository.OrderClaimRepository;
import com.example.shopping.domain.history.entity.StatusHistoryTarget;
import com.example.shopping.domain.history.service.StatusHistoryService;
import com.example.shopping.domain.member.repository.MemberRepository;
import com.example.shopping.domain.order.entity.Order;
import com.example.shopping.domain.order.entity.OrderItem;
import com.example.shopping.domain.order.entity.OrderStatus;
import com.example.shopping.domain.order.entity.ShippingPolicy;
import com.example.shopping.domain.order.repository.OrderRepository;
import com.example.shopping.domain.order.service.RefundAccountStore;
import com.example.shopping.domain.order.service.ShippingPolicyService;
import com.example.shopping.domain.payment.entity.Payment;
import com.example.shopping.domain.payment.entity.PaymentStatus;
import com.example.shopping.domain.payment.gateway.RefundAccount;
import com.example.shopping.domain.payment.repository.PaymentRepository;
import com.example.shopping.domain.product.repository.ProductRepository;
import com.example.shopping.domain.product.repository.ProductSkuRepository;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 취소·반품·교환 신청(#258)의 짧은 트랜잭션들. PG·은행 호출은 이 밖(ClaimService, AdminClaimService, ClaimRefundService)에서
 * 하고 그 앞뒤의 DB 반영만 여기서 한다. 신청 상태와 환불 진행은 조건부 UPDATE로 바꿔 같은 신청을 두 번 완료·환불하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class ClaimTxService {

	/** 취소를 신청할 수 있는 주문 상태(배송 전) */
	static final Set<OrderStatus> CANCEL_CLAIMABLE = EnumSet.of(OrderStatus.PENDING, OrderStatus.WAITING_DEPOSIT,
			OrderStatus.PAID, OrderStatus.PREPARING);
	/** 반품·교환을 신청할 수 있는 주문 상태 */
	static final Set<OrderStatus> RETURN_CLAIMABLE = EnumSet.of(OrderStatus.SHIPPED, OrderStatus.DELIVERED);
	private static final Set<ClaimStatus> ACTIVE = ClaimStatus.ACTIVE;

	private final OrderClaimRepository orderClaimRepository;
	private final OrderRepository orderRepository;
	private final MemberRepository memberRepository;
	private final PaymentRepository paymentRepository;
	private final ProductSkuRepository productSkuRepository;
	private final ProductRepository productRepository;
	private final ShippingPolicyService shippingPolicyService;
	private final OrderBenefitService orderBenefitService;
	private final RefundAccountStore refundAccountStore;
	private final StatusHistoryService statusHistoryService;

	/** 지금 주문 상태에서 이 유형을 신청할 수 있는지 확인한다. 아니면 409(CLAIM_NOT_ALLOWED) */
	static void checkClaimable(Order order, ClaimType type) {
		Set<OrderStatus> allowed = type == ClaimType.CANCEL ? CANCEL_CLAIMABLE : RETURN_CLAIMABLE;
		if (!allowed.contains(order.getStatus())) {
			throw new BusinessException(ErrorCode.CLAIM_NOT_ALLOWED);
		}
	}

	/**
	 * 신청을 접수한다. 같은 회원의 신청을 회원 행 잠금으로 차례로 처리해 한 주문에 처리 중인 신청이 둘 생기지 않게 한다.
	 *
	 * @param refundAccount 확인을 마친 환불 계좌(ClaimService가 트랜잭션 밖에서 확인). 필요 없으면 null
	 */
	@Transactional
	public ClaimResponse create(Long memberId, String orderNo, ClaimCreateRequest request,
			RefundAccount refundAccount) {
		memberRepository.findByIdForUpdate(memberId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
		Order order = orderRepository.findByOrderNo(orderNo)
				.filter(o -> o.getMemberId().equals(memberId))
				.orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
		ClaimType type = request.type();
		checkClaimable(order, type);
		if (orderClaimRepository.existsByOrderIdAndStatusIn(order.getId(), ACTIVE)) {
			throw new BusinessException(ErrorCode.CLAIM_IN_PROGRESS);
		}
		boolean cancel = type == ClaimType.CANCEL;
		if (!cancel && (request.returnMethod() == null || request.returnAddress() == null)) {
			throw new BusinessException(ErrorCode.CLAIM_RETURN_INFO_REQUIRED);
		}

		OrderClaim claim = OrderClaim.create(order, type, request.reason().strip(), request.description().strip(),
				cancel ? null : request.returnMethod(), cancel ? null : request.returnAddress().toAddress());
		Map<OrderItem, Integer> lines = cancel ? cancelLines(order, request.items()) : returnLines(order, request.items());
		// 품목의 옵션 연관(읽기 전용)은 같은 트랜잭션에서 막 만든 주문이면 비어 있으므로 옵션 ID로 상품을 찾는다.
		lines.forEach((item, quantity) -> claim.addItem(item,
				productSkuRepository.getReferenceById(item.getSkuId()).getProduct().getId(), quantity));
		if (request.attachments() != null) {
			request.attachments().forEach(a -> claim.addAttachment(a.fileName().strip(), a.mimeType().strip(),
					a.sizeBytes()));
		}
		orderClaimRepository.save(claim);
		if (refundAccount != null) {
			// 관리자가 완료할 때(환불)와 결과를 모를 때 보정 작업이 다시 보낼 때 쓴다. 완료·거절하면 지운다.
			refundAccountStore.save(order.getId(), refundAccount);
		}
		statusHistoryService.record(StatusHistoryTarget.CLAIM, claim.getId(), ClaimStatus.REQUESTED, "구매자 신청 접수");
		return ClaimResponse.from(claim);
	}

	/** 취소는 주문 전체다. 품목을 보내면 모든 품목을 주문 수량 그대로 넣었는지만 확인한다. */
	private Map<OrderItem, Integer> cancelLines(Order order, List<ClaimCreateRequest.Item> requested) {
		Map<OrderItem, Integer> all = new LinkedHashMap<>();
		order.getItems().forEach(item -> all.put(item, item.getQuantity()));
		if (requested != null && !requested.isEmpty() && !merge(order, requested).equals(all)) {
			throw new BusinessException(ErrorCode.CLAIM_PARTIAL_CANCEL_NOT_SUPPORTED);
		}
		return all;
	}

	/** 반품·교환은 품목이 있어야 하고, 품목마다 아직 반품하지 않은 수량까지다. */
	private Map<OrderItem, Integer> returnLines(Order order, List<ClaimCreateRequest.Item> requested) {
		if (requested == null || requested.isEmpty()) {
			throw new BusinessException(ErrorCode.CLAIM_ITEMS_REQUIRED);
		}
		Map<OrderItem, Integer> lines = merge(order, requested);
		lines.forEach((item, quantity) -> {
			if (quantity > item.returnableQuantity()) {
				throw new BusinessException(ErrorCode.CLAIM_QUANTITY_EXCEEDED);
			}
		});
		return lines;
	}

	/** 같은 품목은 수량을 더한다. 이 주문의 품목이 아니면 400(CLAIM_ITEM_INVALID) */
	private Map<OrderItem, Integer> merge(Order order, List<ClaimCreateRequest.Item> requested) {
		Map<Long, OrderItem> byId = new LinkedHashMap<>();
		order.getItems().forEach(item -> byId.put(item.getId(), item));
		Map<OrderItem, Integer> merged = new LinkedHashMap<>();
		for (ClaimCreateRequest.Item line : requested) {
			OrderItem item = byId.get(line.orderItemId());
			if (item == null) {
				throw new BusinessException(ErrorCode.CLAIM_ITEM_INVALID);
			}
			long quantity = (long) merged.getOrDefault(item, 0) + line.quantity();
			if (quantity > item.getQuantity()) {
				throw new BusinessException(ErrorCode.CLAIM_QUANTITY_EXCEEDED);
			}
			merged.put(item, (int) quantity);
		}
		// 주문 품목 순서로 맞춰 둔다(취소의 전체 비교와 저장 순서가 요청 순서에 흔들리지 않게).
		Map<OrderItem, Integer> ordered = new LinkedHashMap<>();
		order.getItems().stream().filter(merged::containsKey).forEach(item -> ordered.put(item, merged.get(item)));
		return ordered;
	}

	/**
	 * 관리자 상태·메모 변경. 메모를 먼저 바꾸고(상태 쿼리가 영속성 컨텍스트를 비우기 전에 반영되도록) 상태를 바꾼다.
	 * 처리 중(PROCESSING)은 접수에서만, 거절(REJECTED)은 접수·처리 중에서만 된다. 완료는 completeXxx로만 한다.
	 */
	@Transactional
	public void update(Long claimId, AdminClaimUpdateRequest request) {
		OrderClaim claim = find(claimId);
		if (request.adminMemo() != null) {
			claim.changeAdminMemo(request.adminMemo().strip());
		}
		ClaimStatus target = request.status();
		if (target == null || target == claim.getStatus()) {
			return;
		}
		if (target == ClaimStatus.COMPLETED) {
			throw new BusinessException(ErrorCode.CLAIM_COMPLETE_SEPARATELY);
		}
		Set<ClaimStatus> from = switch (target) {
			case PROCESSING -> Set.of(ClaimStatus.REQUESTED);
			case REJECTED -> ACTIVE;
			default -> throw new BusinessException(ErrorCode.CLAIM_STATUS_CHANGE_NOT_ALLOWED);
		};
		if (!from.contains(claim.getStatus())) {
			throw new BusinessException(ErrorCode.CLAIM_STATUS_CHANGE_NOT_ALLOWED);
		}
		if (claim.getRefundStatus() != null) {
			throw new BusinessException(ErrorCode.CLAIM_REFUND_IN_PROGRESS);
		}
		Long orderId = claim.getOrderId();
		if (target == ClaimStatus.REJECTED && claim.getType() == ClaimType.CANCEL
				&& orderRepository.findById(orderId).map(Order::getStatus).orElse(null) == OrderStatus.CANCEL_REQUESTED) {
			// PG 취소 결과를 확인하고 있는 주문은 취소가 끝날 수 있어 거절하지 않는다(끝나면 신청도 자동으로 완료된다).
			throw new BusinessException(ErrorCode.CLAIM_STATUS_CHANGE_NOT_ALLOWED);
		}
		if (orderClaimRepository.changeStatus(claimId, from, target, LocalDateTime.now()) != 1) {
			throw stateError(claimId);
		}
		if (target == ClaimStatus.REJECTED) {
			refundAccountStore.delete(orderId);
		}
		statusHistoryService.record(StatusHistoryTarget.CLAIM, claimId, target, "관리자 상태 변경");
	}

	/** 관리자 화면에 보여 줄 신청과 상태 이력 */
	@Transactional(readOnly = true)
	public AdminClaimResponse adminDetail(Long claimId) {
		return AdminClaimResponse.of(find(claimId), statusHistoryService.list(StatusHistoryTarget.CLAIM, claimId));
	}

	/** 취소를 PG에 요청했지만 결과를 모를 때 접수 → 처리 중으로 바꾼다. 취소가 끝나면(보정 작업 포함) 자동으로 완료된다. */
	@Transactional
	public void markProcessing(Long claimId, String note) {
		if (orderClaimRepository.changeStatus(claimId, Set.of(ClaimStatus.REQUESTED), ClaimStatus.PROCESSING,
				LocalDateTime.now()) == 1) {
			statusHistoryService.record(StatusHistoryTarget.CLAIM, claimId, ClaimStatus.PROCESSING, note);
		}
	}

	/** 이미 취소·만료된 주문의 취소 신청을 완료한다(주문이 다른 경로로 먼저 끝난 경우). */
	@Transactional
	public void completeWithoutRefund(Long claimId, String note) {
		if (orderClaimRepository.complete(claimId, ACTIVE, ClaimStatus.COMPLETED, 0, LocalDateTime.now()) != 1) {
			throw stateError(claimId);
		}
		statusHistoryService.record(StatusHistoryTarget.CLAIM, claimId, ClaimStatus.COMPLETED, note);
	}

	/**
	 * 교환 완료. 재고와 결제는 바꾸지 않고(교환 상품 발송은 운영자가 한다), 고객 사유면 고객이 낼 교환 배송비를 남긴다.
	 * 반품 배송비 묶음(combineReturnShipping)을 끄면 품목마다 받는다.
	 */
	@Transactional
	public void completeExchange(Long claimId, boolean buyerPays) {
		OrderClaim claim = find(claimId);
		ShippingPolicy policy = shippingPolicyService.current();
		long fee = buyerPays ? perClaimFee(policy.getExchangeShippingFee(), policy, claim) : 0;
		if (orderClaimRepository.complete(claimId, ACTIVE, ClaimStatus.COMPLETED, fee, LocalDateTime.now()) != 1) {
			throw stateError(claimId);
		}
		statusHistoryService.record(StatusHistoryTarget.CLAIM, claimId, ClaimStatus.COMPLETED, "교환 완료");
	}

	/**
	 * 반품 환불을 시작한다. 환불 금액을 계산해 신청에 저장하고(같은 반품을 두 번 환불하지 않게 조건부 UPDATE) PG에 보낼 값을 돌려준다.
	 *
	 * @param buyerPays       고객 사유인지(반품 배송비를 환불에서 뺀다)
	 * @param restock         반품 상품을 재고로 되돌릴지
	 * @param overrideAccount 고객이 신청할 때 보낸 계좌 대신 쓸 환불 계좌(확인을 마친 것). 없으면 null
	 */
	@Transactional
	public RefundPlan startRefund(Long claimId, boolean buyerPays, boolean restock, RefundAccount overrideAccount) {
		OrderClaim claim = find(claimId);
		if (claim.getType() != ClaimType.RETURN || !claim.getStatus().isActive()) {
			throw new BusinessException(ErrorCode.CLAIM_STATUS_CHANGE_NOT_ALLOWED);
		}
		if (claim.getRefundStatus() != null) {
			throw new BusinessException(ErrorCode.CLAIM_REFUND_IN_PROGRESS);
		}
		Order order = orderRepository.findById(claim.getOrderId())
				.orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
		Payment payment = donePayment(order.getId());

		Map<Long, Integer> claimed = new LinkedHashMap<>();
		claim.getItems().forEach(item -> claimed.merge(item.getOrderItemId(), item.getQuantity(), Integer::sum));
		boolean allReturned = true;
		for (OrderItem item : order.getItems()) {
			int quantity = claimed.getOrDefault(item.getId(), 0);
			if (quantity > item.returnableQuantity()) {
				throw new BusinessException(ErrorCode.CLAIM_QUANTITY_EXCEEDED);
			}
			allReturned &= item.getReturnedQuantity() + quantity == item.getQuantity();
		}

		long returnedBefore = 0;
		long benefitBefore = 0;
		long pointsBefore = 0;
		for (OrderClaim previous : orderClaimRepository.findByOrderIdAndTypeAndStatus(order.getId(), ClaimType.RETURN,
				ClaimStatus.COMPLETED)) {
			returnedBefore = Math.addExact(returnedBefore, previous.itemAmount());
			benefitBefore = Math.addExact(benefitBefore, previous.getPointsShare() + previous.getCouponDiscountShare());
			pointsBefore = Math.addExact(pointsBefore, previous.getPointsShare());
		}
		ShippingPolicy policy = shippingPolicyService.current();
		ReturnRefundCalculator.Result result = ReturnRefundCalculator.calculate(new ReturnRefundCalculator.Input(
				order.getItemAmount(), order.getDiscountAmount(), order.getPointsUsed(), order.getShippingFee(),
				returnedBefore, benefitBefore, pointsBefore, claim.itemAmount(), allReturned,
				perClaimFee(policy.getReturnShippingFee(), policy, claim), !buyerPays));
		long balanceBefore = payment.getBalanceAmount();
		if (result.refundAmount() > balanceBefore) {
			throw new IllegalStateException("반품 환불 금액이 남은 결제 금액보다 큽니다: claim=" + claimId + ", refund="
					+ result.refundAmount() + ", balance=" + balanceBefore);
		}

		boolean accountRequired = payment.isVirtualAccount() && result.refundAmount() > 0;
		RefundAccount account = null;
		if (accountRequired) {
			account = overrideAccount != null ? overrideAccount
					: refundAccountStore.find(order.getId())
							.orElseThrow(() -> new BusinessException(ErrorCode.REFUND_ACCOUNT_REQUIRED));
			if (overrideAccount != null) {
				refundAccountStore.save(order.getId(), overrideAccount);
			}
		}
		String idempotencyKey = "claim-refund-" + UUID.randomUUID();
		LocalDateTime now = LocalDateTime.now();
		if (orderClaimRepository.startRefund(claimId, ACTIVE, ClaimRefundStatus.REQUESTED, idempotencyKey,
				result.refundAmount(), result.refundPoints(), result.pointsShare(), result.couponDiscountShare(),
				result.shippingFee(), result.shippingFeeRefund(), restock, balanceBefore, now) != 1) {
			throw stateError(claimId);
		}
		return new RefundPlan(claimId, order.getOrderNo(), order.getTotalAmount(), payment.getPaymentKey(),
				result.refundAmount(), balanceBefore, idempotencyKey, accountRequired, account, now);
	}

	/**
	 * 환불을 시작했지만 끝나지 않은 반품의 PG 요청 값(보정 작업용). 이미 끝났거나 되돌렸으면 null.
	 * 입금까지 끝난 가상계좌인데 저장한 계좌가 없거나 풀 수 없으면 refundAccount가 null이다.
	 */
	@Transactional(readOnly = true)
	public RefundPlan pendingRefund(Long claimId) {
		OrderClaim claim = orderClaimRepository.findById(claimId).orElse(null);
		if (claim == null || claim.getRefundStatus() != ClaimRefundStatus.REQUESTED) {
			return null;
		}
		Order order = orderRepository.findById(claim.getOrderId()).orElseThrow();
		Payment payment = donePayment(order.getId());
		boolean accountRequired = payment.isVirtualAccount() && claim.getRefundAmount() > 0;
		RefundAccount account = accountRequired ? refundAccountStore.find(order.getId()).orElse(null) : null;
		return new RefundPlan(claimId, order.getOrderNo(), order.getTotalAmount(), payment.getPaymentKey(),
				claim.getRefundAmount(), claim.getRefundBalanceBefore(), claim.getRefundIdempotencyKey(),
				accountRequired, account, claim.getRefundRequestedAt());
	}

	/**
	 * 환불이 확인된 반품을 완료한다. 품목에 반품 수량을 더하고, 남은 결제 금액·재고·판매 수량·적립금을 반영하고, 주문 상품을 모두
	 * 반품했으면 쿠폰을 되돌린다. 두 번 불려도 한 번만 반영된다.
	 *
	 * @param balanceAfter PG가 알려 준 남은 결제 금액. PG를 부르지 않았으면(환불할 돈이 없으면) null
	 * @return 이번에 완료했으면 true
	 */
	@Transactional
	public boolean finishRefund(Long claimId, Long balanceAfter) {
		OrderClaim claim = orderClaimRepository.findById(claimId).orElse(null);
		if (claim == null || claim.getRefundStatus() != ClaimRefundStatus.REQUESTED) {
			return false;
		}
		// 조건부 UPDATE가 영속성 컨텍스트를 비우므로 값을 먼저 꺼내 둔다.
		Long orderId = claim.getOrderId();
		Long memberId = claim.getMemberId();
		boolean restock = Boolean.TRUE.equals(claim.getRestock());
		long refundPoints = claim.getRefundPoints();
		List<OrderClaimItem> items = List.copyOf(claim.getItems());
		Map<Long, Integer> returned = new LinkedHashMap<>();
		items.forEach(item -> returned.merge(item.getOrderItemId(), item.getQuantity(), Integer::sum));
		List<long[]> skuQuantities = items.stream()
				.map(item -> new long[] { item.getSkuId(), item.getQuantity() })
				.toList();

		LocalDateTime now = LocalDateTime.now();
		if (orderClaimRepository.finishRefund(claimId, ClaimRefundStatus.REQUESTED, ClaimRefundStatus.DONE,
				ClaimStatus.COMPLETED, now) != 1) {
			return false;
		}
		Order order = orderRepository.findById(orderId).orElseThrow();
		boolean allReturned = true;
		for (OrderItem item : order.getItems()) {
			Integer quantity = returned.get(item.getId());
			if (quantity != null) {
				item.markReturned(quantity);
			}
			allReturned &= item.returnableQuantity() == 0;
		}
		if (balanceAfter != null) {
			donePayment(orderId).recordPartialCancel(balanceAfter);
		}
		// 아래 쿼리들은 실행 전에 위 변경을 반영(flush)하고 영속성 컨텍스트를 비운다.
		// 주문할 때처럼 회원(적립금)을 옵션 재고보다 먼저 잠근다.
		orderBenefitService.returnPoints(memberId, orderId, refundPoints, now);
		if (allReturned) {
			orderBenefitService.restoreCoupon(orderId);
		}
		for (long[] line : skuQuantities) {
			if (restock) {
				productSkuRepository.increaseStock(line[0], (int) line[1]);
			}
			productRepository.addSalesCount(line[0], -line[1]);
		}
		refundAccountStore.delete(orderId);
		statusHistoryService.record(StatusHistoryTarget.CLAIM, claimId, ClaimStatus.COMPLETED, "반품 환불 완료");
		return true;
	}

	/** PG가 환불을 거절했을 때 환불 시작 전으로 되돌린다(관리자가 다시 완료할 수 있다). */
	@Transactional
	public void revertRefund(Long claimId) {
		orderClaimRepository.revertRefund(claimId, ClaimRefundStatus.REQUESTED, LocalDateTime.now());
	}

	/** 반품·교환 배송비. 여러 품목을 한 번에 보내도 한 번만 받는 설정(combineReturnShipping)을 끄면 품목마다 받는다. */
	private static long perClaimFee(long fee, ShippingPolicy policy, OrderClaim claim) {
		return policy.isCombineReturnShipping() ? fee : Math.multiplyExact(fee, claim.getItems().size());
	}

	private Payment donePayment(Long orderId) {
		return paymentRepository.findFirstByOrderIdOrderByIdDesc(orderId)
				.filter(p -> p.getStatus() == PaymentStatus.DONE)
				.orElseThrow(() -> new BusinessException(ErrorCode.CLAIM_NOT_ALLOWED));
	}

	private OrderClaim find(Long claimId) {
		return orderClaimRepository.findById(claimId)
				.orElseThrow(() -> new BusinessException(ErrorCode.CLAIM_NOT_FOUND));
	}

	/** 조건부 UPDATE가 바꾸지 못한 이유. 그사이 환불이 시작됐으면 409(CLAIM_REFUND_IN_PROGRESS), 아니면 상태가 바뀐 것이다. */
	private BusinessException stateError(Long claimId) {
		boolean refunding = orderClaimRepository.findById(claimId)
				.filter(current -> current.getRefundStatus() == ClaimRefundStatus.REQUESTED)
				.isPresent();
		return new BusinessException(refunding ? ErrorCode.CLAIM_REFUND_IN_PROGRESS
				: ErrorCode.CLAIM_STATUS_CHANGE_NOT_ALLOWED);
	}
}
