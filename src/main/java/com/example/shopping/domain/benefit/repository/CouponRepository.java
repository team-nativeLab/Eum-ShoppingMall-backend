package com.example.shopping.domain.benefit.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.benefit.entity.Coupon;
import com.example.shopping.domain.benefit.entity.CouponIssueMethod;

public interface CouponRepository extends JpaRepository<Coupon, Long> {

	Page<Coupon> findAllByOrderByIdDesc(Pageable pageable);

	Optional<Coupon> findByCode(String code);

	boolean existsByCodeAndIdNot(String code, Long id);

	boolean existsByCode(String code);

	/** 지금 진행 중인(중지하지 않았고 발급 기간 안인) 쿠폰. 발급 수가 다 찼는지는 따로 본다 */
	@Query("""
			select c from Coupon c
			where c.paused = false and c.startsAt <= :today and c.endsAt >= :today
			order by c.id desc
			""")
	List<Coupon> findActive(@Param("today") LocalDate today);

	/** 지금 진행 중인 쿠폰 중 받는 방법이 issueMethod인 것 */
	@Query("""
			select c from Coupon c
			where c.issueMethod = :issueMethod and c.paused = false and c.startsAt <= :today and c.endsAt >= :today
			order by c.id desc
			""")
	List<Coupon> findActive(@Param("issueMethod") CouponIssueMethod issueMethod, @Param("today") LocalDate today);

	/** 발급 수를 하나 늘린다. 발급 제한에 걸렸으면 0 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update Coupon c set c.issuedCount = c.issuedCount + 1
			where c.id = :id and (c.issueLimit is null or c.issuedCount < c.issueLimit)
			""")
	int increaseIssued(@Param("id") Long id);
}
