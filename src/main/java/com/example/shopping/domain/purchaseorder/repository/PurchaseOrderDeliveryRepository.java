package com.example.shopping.domain.purchaseorder.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.purchaseorder.entity.PurchaseOrderDelivery;

public interface PurchaseOrderDeliveryRepository extends JpaRepository<PurchaseOrderDelivery, Long> {

	/** 이번 전송으로 보내는 중인 품목. 그사이 다른 처리로 상태가 바뀐 품목은 빠진다. */
	@Query("""
			select d from PurchaseOrderDelivery d
			where d.deliveryNo = :deliveryNo
			  and d.status = com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryStatus.SENDING
			""")
	List<PurchaseOrderDelivery> findSending(@Param("deliveryNo") String deliveryNo);

	/** 보내는 중에 멈춘 품목을 결과 확인 필요로 바꾼다. 갔을 수도 있으므로 다시 보내지 않는다. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update PurchaseOrderDelivery d
			set d.status = com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryStatus.UNKNOWN,
			    d.failureReason = com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryFailure.RESULT_UNKNOWN
			where d.status = com.example.shopping.domain.purchaseorder.entity.PurchaseDeliveryStatus.SENDING
			  and d.lastAttemptedAt < :before
			""")
	int expireSending(@Param("before") LocalDateTime before);
}
