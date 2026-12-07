package com.example.shopping.domain.benefit.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.LockModeType;

import com.example.shopping.domain.benefit.entity.AdminPointIdempotencyRecord;

public interface AdminPointIdempotencyRepository extends JpaRepository<AdminPointIdempotencyRecord, Long> {

	Optional<AdminPointIdempotencyRecord> findByAdminIdAndIdempotencyKey(Long adminId, String idempotencyKey);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from AdminPointIdempotencyRecord r where r.adminId = :adminId and r.idempotencyKey = :key")
	Optional<AdminPointIdempotencyRecord> findForUpdate(@Param("adminId") Long adminId, @Param("key") String key);

	@Query("select r.id from AdminPointIdempotencyRecord r where r.createdAt < :cutoff order by r.createdAt, r.id")
	List<Long> findIdsCreatedBefore(@Param("cutoff") LocalDateTime cutoff, Pageable pageable);

	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from AdminPointIdempotencyRecord r where r.id in :ids")
	int deleteBatchByIds(@Param("ids") List<Long> ids);
}
