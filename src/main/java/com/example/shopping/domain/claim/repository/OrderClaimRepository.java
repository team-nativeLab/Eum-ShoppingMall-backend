package com.example.shopping.domain.claim.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.claim.entity.ClaimRefundStatus;
import com.example.shopping.domain.claim.entity.ClaimStatus;
import com.example.shopping.domain.claim.entity.ClaimType;
import com.example.shopping.domain.claim.entity.OrderClaim;

public interface OrderClaimRepository extends JpaRepository<OrderClaim, Long> {

	boolean existsByOrderIdAndStatusIn(Long orderId, Collection<ClaimStatus> statuses);

	boolean existsByOrderIdAndTypeAndStatusIn(Long orderId, ClaimType type, Collection<ClaimStatus> statuses);

	Page<OrderClaim> findByMemberIdOrderByIdDesc(Long memberId, Pageable pageable);

	Page<OrderClaim> findByMemberIdAndOrderNoOrderByIdDesc(Long memberId, String orderNo, Pageable pageable);

	List<OrderClaim> findByOrderIdAndTypeAndStatus(Long orderId, ClaimType type, ClaimStatus status);

	/** 관리자 목록. 조건을 보내지 않으면(null) 그 조건은 보지 않는다. 최근 신청부터 */
	@Query("""
			select c from OrderClaim c
			where (:type is null or c.type = :type)
			  and (:status is null or c.status = :status)
			  and (:orderNo is null or c.orderNo = :orderNo)
			  and (:memberId is null or c.memberId = :memberId)
			order by c.id desc
			""")
	Page<OrderClaim> search(@Param("type") ClaimType type, @Param("status") ClaimStatus status,
			@Param("orderNo") String orderNo, @Param("memberId") Long memberId, Pageable pageable);

	@Query("select c.id from OrderClaim c where c.orderId = :orderId and c.type = :type and c.status in :statuses")
	List<Long> findIds(@Param("orderId") Long orderId, @Param("type") ClaimType type,
			@Param("statuses") Collection<ClaimStatus> statuses);

	/** 상태를 바꾼다(처리 중·거절). 환불을 시작한 신청은 바꾸지 않는다. 바뀌지 않았으면 0 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update OrderClaim c set c.status = :to, c.updatedAt = :now
			where c.id = :id and c.status in :from and c.refundStatus is null
			""")
	int changeStatus(@Param("id") Long id, @Param("from") Collection<ClaimStatus> from, @Param("to") ClaimStatus to,
			@Param("now") LocalDateTime now);

	/** 환불 없이 완료한다(취소·교환). shippingFee는 교환이면 고객이 낼 교환 배송비. 바뀌지 않았으면 0 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update OrderClaim c set c.status = :completed, c.shippingFee = :shippingFee, c.completedAt = :now,
			    c.updatedAt = :now
			where c.id = :id and c.status in :from and c.refundStatus is null
			""")
	int complete(@Param("id") Long id, @Param("from") Collection<ClaimStatus> from,
			@Param("completed") ClaimStatus completed, @Param("shippingFee") long shippingFee,
			@Param("now") LocalDateTime now);

	/** 교환을 완료한다. shippingFee는 고객이 낼 교환 배송비, restock은 돌려받은 상품을 재고로 되돌렸는지. 바뀌지 않았으면 0 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update OrderClaim c set c.status = :completed, c.shippingFee = :shippingFee, c.restock = :restock,
			    c.completedAt = :now, c.updatedAt = :now
			where c.id = :id and c.status in :from and c.refundStatus is null
			""")
	int completeExchange(@Param("id") Long id, @Param("from") Collection<ClaimStatus> from,
			@Param("completed") ClaimStatus completed, @Param("shippingFee") long shippingFee,
			@Param("restock") boolean restock, @Param("now") LocalDateTime now);

	/** 반품 환불을 시작한다. 이미 시작했거나 끝난 신청이면 0(같은 반품을 두 번 환불하지 않는다) */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update OrderClaim c set c.refundStatus = :requested, c.refundIdempotencyKey = :idempotencyKey,
			    c.refundAmount = :refundAmount, c.refundPoints = :refundPoints, c.pointsShare = :pointsShare,
			    c.couponDiscountShare = :couponDiscountShare, c.shippingFee = :shippingFee,
			    c.shippingFeeRefund = :shippingFeeRefund, c.restock = :restock,
			    c.refundBalanceBefore = :balanceBefore, c.refundRequestedAt = :now, c.updatedAt = :now
			where c.id = :id and c.status in :from and c.refundStatus is null
			""")
	int startRefund(@Param("id") Long id, @Param("from") Collection<ClaimStatus> from,
			@Param("requested") ClaimRefundStatus requested, @Param("idempotencyKey") String idempotencyKey,
			@Param("refundAmount") long refundAmount, @Param("refundPoints") long refundPoints,
			@Param("pointsShare") long pointsShare, @Param("couponDiscountShare") long couponDiscountShare,
			@Param("shippingFee") long shippingFee, @Param("shippingFeeRefund") long shippingFeeRefund,
			@Param("restock") boolean restock, @Param("balanceBefore") long balanceBefore,
			@Param("now") LocalDateTime now);

	/** 환불이 확인된 반품을 완료한다. 이미 완료했으면 0 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update OrderClaim c set c.status = :completed, c.refundStatus = :done, c.completedAt = :now,
			    c.updatedAt = :now
			where c.id = :id and c.refundStatus = :requested
			""")
	int finishRefund(@Param("id") Long id, @Param("requested") ClaimRefundStatus requested,
			@Param("done") ClaimRefundStatus done, @Param("completed") ClaimStatus completed,
			@Param("now") LocalDateTime now);

	/** PG가 환불을 거절하면 환불 시작 전으로 되돌린다(관리자가 다시 완료할 수 있다). */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update OrderClaim c set c.refundStatus = null, c.refundIdempotencyKey = null, c.refundAmount = 0,
			    c.refundPoints = 0, c.pointsShare = 0, c.couponDiscountShare = 0, c.shippingFee = 0,
			    c.shippingFeeRefund = 0, c.restock = null, c.refundBalanceBefore = null, c.refundRequestedAt = null,
			    c.updatedAt = :now
			where c.id = :id and c.refundStatus = :requested
			""")
	int revertRefund(@Param("id") Long id, @Param("requested") ClaimRefundStatus requested,
			@Param("now") LocalDateTime now);

	/** PG 응답을 받지 못해 환불 확인 중에 멈춘 반품. 오래된 것부터 */
	@Query("""
			select c.id from OrderClaim c
			where c.refundStatus = :requested and c.refundRequestedAt < :before
			order by c.refundRequestedAt
			""")
	List<Long> findStuckRefundIds(@Param("requested") ClaimRefundStatus requested,
			@Param("before") LocalDateTime before, Pageable pageable);
}
