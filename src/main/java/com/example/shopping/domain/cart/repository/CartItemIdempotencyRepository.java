package com.example.shopping.domain.cart.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.cart.entity.CartItemIdempotencyRecord;

public interface CartItemIdempotencyRepository extends JpaRepository<CartItemIdempotencyRecord, Long> {

	Optional<CartItemIdempotencyRecord> findByMemberIdAndIdempotencyKey(Long memberId, String idempotencyKey);

	@Query("select r.id from CartItemIdempotencyRecord r where r.createdAt < :cutoff order by r.createdAt, r.id")
	List<Long> findIdsCreatedBefore(@Param("cutoff") LocalDateTime cutoff, Pageable pageable);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from CartItemIdempotencyRecord r where r.id in :ids")
	int deleteBatchByIds(@Param("ids") List<Long> ids);
}
