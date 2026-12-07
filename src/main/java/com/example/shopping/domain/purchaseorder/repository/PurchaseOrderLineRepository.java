package com.example.shopping.domain.purchaseorder.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.order.entity.OrderItem;
import com.example.shopping.domain.order.entity.OrderStatus;

/** 발주 관리용 주문 품목 조회와 발주 전송 표시 */
public interface PurchaseOrderLineRepository extends Repository<OrderItem, Long> {

	/** 이 상태인 주문의 품목 전부(취소한 품목 포함). 주문 ID·품목 ID 순이라 라인 번호를 이 순서로 매긴다. */
	@Query("""
			select new com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow(
			    i.id, o.id, o.orderNo, o.createdAt, o.status, i.productName, i.optionName, i.quantity, i.status,
			    i.purchaseSentAt, p.supplierId)
			from OrderItem i join i.order o join i.sku s join s.product p
			where o.status in :statuses
			order by o.id, i.id
			""")
	List<PurchaseOrderLineRow> findLinesByOrderStatus(@Param("statuses") Collection<OrderStatus> statuses);

	/** 고른 주문의 품목 전부(취소한 품목 포함). 주문 ID·품목 ID 순 */
	@Query("""
			select new com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow(
			    i.id, o.id, o.orderNo, o.createdAt, o.status, i.productName, i.optionName, i.quantity, i.status,
			    i.purchaseSentAt, p.supplierId)
			from OrderItem i join i.order o join i.sku s join s.product p
			where o.id in :orderIds
			order by o.id, i.id
			""")
	List<PurchaseOrderLineRow> findLinesByOrderIds(@Param("orderIds") Collection<Long> orderIds);

	/**
	 * 아직 보내지 않은 품목만 보낸 것으로 표시한다. 이미 보낸 품목은 바꾸지 않고 0을 돌려준다.
	 * 조건을 갱신문에 넣어 같은 품목에 동시에 들어온 요청 중 하나만 1을 받는다(두 번 보내지 않는다).
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update OrderItem i set i.purchaseSentAt = :sentAt where i.id = :itemId and i.purchaseSentAt is null")
	int markSent(@Param("itemId") Long itemId, @Param("sentAt") LocalDateTime sentAt);
}
