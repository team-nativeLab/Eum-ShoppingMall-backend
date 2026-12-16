package com.example.shopping.domain.notification.repository;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.notification.entity.MemberNotification;

public interface MemberNotificationRepository extends JpaRepository<MemberNotification, Long> {

	Page<MemberNotification> findByMemberIdOrderByIdDesc(Long memberId, Pageable pageable);

	long countByMemberIdAndReadAtIsNull(Long memberId);

	boolean existsByIdAndMemberId(Long id, Long memberId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update MemberNotification n set n.readAt = :now, n.updatedAt = :now
			where n.id = :id and n.memberId = :memberId and n.readAt is null
			""")
	int markRead(@Param("id") Long id, @Param("memberId") Long memberId, @Param("now") LocalDateTime now);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update MemberNotification n set n.readAt = :now, n.updatedAt = :now
			where n.memberId = :memberId and n.readAt is null
			""")
	int markAllRead(@Param("memberId") Long memberId, @Param("now") LocalDateTime now);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from MemberNotification n where n.memberId = :memberId")
	int deleteAllByMemberId(@Param("memberId") Long memberId);
}
