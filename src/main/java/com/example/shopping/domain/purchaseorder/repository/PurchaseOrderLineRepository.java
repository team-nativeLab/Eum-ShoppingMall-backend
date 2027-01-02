package com.example.shopping.domain.purchaseorder.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.order.entity.Order;
import com.example.shopping.domain.order.entity.OrderItem;
import com.example.shopping.domain.order.entity.OrderStatus;

import jakarta.persistence.LockModeType;

/** 발주 관리용 주문 품목 조회와 발주 전송 표시 */
public interface PurchaseOrderLineRepository extends Repository<OrderItem, Long> {

	/** 이 상태인 주문의 품목 전부(취소한 품목 포함). 주문 ID·품목 ID 순이라 라인 번호를 이 순서로 매긴다. */
	@Query("""
			select new com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow(
			    i.id, o.id, o.orderNo, o.createdAt, o.status, i.productName, i.optionName, i.quantity, i.status,
			    i.purchaseSentAt, p.supplierId, d.status, d.attemptCount, d.lastAttemptedAt, d.failureReason, d.deliveryNo)
			from OrderItem i join i.order o join i.sku s join s.product p
			    left join PurchaseOrderDelivery d on d.orderItemId = i.id
			where o.status in :statuses
			order by o.id, i.id
			""")
	List<PurchaseOrderLineRow> findLinesByOrderStatus(@Param("statuses") Collection<OrderStatus> statuses);

	/** 고른 주문의 품목 전부(취소한 품목 포함). 주문 ID·품목 ID 순 */
	@Query("""
			select new com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow(
			    i.id, o.id, o.orderNo, o.createdAt, o.status, i.productName, i.optionName, i.quantity, i.status,
			    i.purchaseSentAt, p.supplierId, d.status, d.attemptCount, d.lastAttemptedAt, d.failureReason, d.deliveryNo)
			from OrderItem i join i.order o join i.sku s join s.product p
			    left join PurchaseOrderDelivery d on d.orderItemId = i.id
			where o.id in :orderIds
			order by o.id, i.id
			""")
	List<PurchaseOrderLineRow> findLinesByOrderIds(@Param("orderIds") Collection<Long> orderIds);

	/** 고른 품목. 주문 시각·품목 ID 순 */
	@Query("""
			select new com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow(
			    i.id, o.id, o.orderNo, o.createdAt, o.status, i.productName, i.optionName, i.quantity, i.status,
			    i.purchaseSentAt, p.supplierId, d.status, d.attemptCount, d.lastAttemptedAt, d.failureReason, d.deliveryNo)
			from OrderItem i join i.order o join i.sku s join s.product p
			    left join PurchaseOrderDelivery d on d.orderItemId = i.id
			where i.id in :itemIds
			order by o.createdAt, i.id
			""")
	List<PurchaseOrderLineRow> findLinesByItemIds(@Param("itemIds") Collection<Long> itemIds);

	/** 발주처가 있는 수집 대상(결제완료·상품준비중이고 취소하지 않았으며 아직 보내지 않은 품목). 발주처·품목 ID 순 */
	@Query("""
			select new com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow(
			    i.id, o.id, o.orderNo, o.createdAt, o.status, i.productName, i.optionName, i.quantity, i.status,
			    i.purchaseSentAt, p.supplierId, d.status, d.attemptCount, d.lastAttemptedAt, d.failureReason, d.deliveryNo)
			from OrderItem i join i.order o join i.sku s join s.product p
			    left join PurchaseOrderDelivery d on d.orderItemId = i.id
			where o.status in (com.example.shopping.domain.order.entity.OrderStatus.PAID,
			                   com.example.shopping.domain.order.entity.OrderStatus.PREPARING)
			  and i.status <> com.example.shopping.domain.order.entity.OrderItemStatus.CANCELED
			  and i.purchaseSentAt is null and p.supplierId is not null
			order by p.supplierId, i.id
			""")
	List<PurchaseOrderLineRow> findWaitingLines();

	/**
	 * 주문을 잠근다(#314). 발주를 보내거나 보냈다고 표시하는 동안 취소되거나 다른 발주와 겹치지 않게 한다.
	 * 트랜잭션에서 가장 먼저 불러야 한다. 그 뒤에 읽는 값이 잠근 뒤의 최신 상태다.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select o from Order o where o.id in :orderIds order by o.id")
	List<Order> lockOrders(@Param("orderIds") Collection<Long> orderIds);

	/**
	 * 아직 보내지 않은 품목만 보낸 것으로 표시한다. 이미 보낸 품목은 바꾸지 않고 0을 돌려준다.
	 * 조건을 갱신문에 넣어 같은 품목에 동시에 들어온 요청 중 하나만 1을 받는다(두 번 보내지 않는다).
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update OrderItem i set i.purchaseSentAt = :sentAt where i.id = :itemId and i.purchaseSentAt is null")
	int markSent(@Param("itemId") Long itemId, @Param("sentAt") LocalDateTime sentAt);
}
