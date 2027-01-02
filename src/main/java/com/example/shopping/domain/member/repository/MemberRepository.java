package com.example.shopping.domain.member.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.member.entity.BusinessStatus;
import com.example.shopping.domain.member.entity.Member;
import com.example.shopping.domain.member.entity.MemberRole;
import com.example.shopping.domain.member.entity.MemberStatus;

import jakarta.persistence.LockModeType;

public interface MemberRepository extends JpaRepository<Member, Long> {

	Optional<Member> findByEmail(String email);

	boolean existsByEmail(String email);

	/** 이메일 찾기(#234). 이름과 휴대폰 번호(숫자만)가 같은 회원 */
	List<Member> findTop5ByNameAndPhoneAndStatusAndRoleOrderByIdAsc(String name, String phone, MemberStatus status,
			MemberRole role);

	/**
	 * 상태(#231)·사업자 회원 신청 상태(#283)와 검색어는 선택 조건이다. 검색어는 이메일·이름에서 찾고, 회원 ID는 정확히 일치할 때만 찾는다(#313). 두 패턴은 LikePatterns로 만들고 함께 null이거나 함께 값이 있다.
	 * 이메일은 소문자로 저장하므로 이메일 패턴도 소문자로 넘긴다.
	 *
	 * @param memberId 검색어가 회원 ID일 수 있으면 그 번호, 아니면 null
	 */
	@Query("""
			select m from Member m
			where (:status is null or m.status = :status)
			  and (:businessStatus is null or m.businessStatus = :businessStatus)
			  and (:emailPattern is null
			   or m.email like :emailPattern escape '\\'
			   or m.name like :namePattern escape '\\'
			   or m.id = :memberId)
			""")
	Page<Member> search(@Param("status") MemberStatus status, @Param("businessStatus") BusinessStatus businessStatus,
			@Param("emailPattern") String emailPattern,
			@Param("namePattern") String namePattern, @Param("memberId") Long memberId, Pageable pageable);

	long countByRoleAndCreatedAtGreaterThanEqual(MemberRole role, LocalDateTime from);

	/**
	 * 여러 회원 행을 ID 순서대로 잠근다(#283 관리자 쿠폰 발급). 회원 행을 먼저 잠그고 쿠폰 행을 바꾸는 순서를 회원 쿠폰 받기와 맞춘다.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from Member m where m.id in :ids order by m.id")
	List<Member> findAllByIdInForUpdate(@Param("ids") Collection<Long> ids);

	/** 한 회원의 동시 요청(장바구니 담기 등)을 한 줄로 세운다. 다른 회원의 요청은 기다리지 않는다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select m from Member m where m.id = :id")
	Optional<Member> findByIdForUpdate(@Param("id") Long id);
}
