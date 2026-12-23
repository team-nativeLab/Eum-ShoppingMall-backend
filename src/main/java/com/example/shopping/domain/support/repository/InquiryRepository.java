package com.example.shopping.domain.support.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.support.entity.Inquiry;
import com.example.shopping.domain.support.entity.InquiryStatus;

public interface InquiryRepository extends JpaRepository<Inquiry, Long> {

	Page<Inquiry> findByStatus(InquiryStatus status, Pageable pageable);

	Page<Inquiry> findByMemberId(Long memberId, Pageable pageable);

	long countByStatus(InquiryStatus status);

	Optional<Inquiry> findByIdempotencyKey(String idempotencyKey);

	/** 회원이 최근에 접수한 문의(#299). 같은 내용을 다시 보냈는지 가릴 때 쓴다. */
	@Query("select i from Inquiry i where i.memberId = :memberId and i.createdAt >= :since order by i.id desc")
	List<Inquiry> findRecentByMember(@Param("memberId") Long memberId, @Param("since") LocalDateTime since,
			Pageable pageable);

	/** 같은 전화번호나 이메일로 최근에 접수한 비회원 문의(#299) */
	@Query("""
			select i from Inquiry i
			where i.memberId is null and i.createdAt >= :since
			  and (i.contactPhone = :contactPhone or i.contactEmail = :contactEmail)
			order by i.id desc
			""")
	List<Inquiry> findRecentGuest(@Param("since") LocalDateTime since, @Param("contactPhone") String contactPhone,
			@Param("contactEmail") String contactEmail, Pageable pageable);

	/** 보존 기간(7일)이 지난 접수 재전송 키를 비워 새 접수에 쓸 수 있게 한다(#299). */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update Inquiry i set i.idempotencyKey = null where i.idempotencyKey = :key and i.createdAt < :before")
	int releaseIdempotencyKey(@Param("key") String key, @Param("before") LocalDateTime before);

	/** 회원 본인의 답변 전 문의만 지운다(#299). 조건이 맞지 않으면 0이다. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from Inquiry i where i.id = :id and i.memberId = :memberId and i.status = :status")
	int deleteByIdAndMemberIdAndStatus(@Param("id") Long id, @Param("memberId") Long memberId,
			@Param("status") InquiryStatus status);

	/** 답변 전 비회원 문의만 지운다(#303). 비밀번호를 확인한 뒤 부른다. 조건이 맞지 않으면 0이다. */
	@Transactional
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from Inquiry i where i.id = :id and i.memberId is null and i.status = :status")
	int deleteGuestByIdAndStatus(@Param("id") Long id, @Param("status") InquiryStatus status);
}
