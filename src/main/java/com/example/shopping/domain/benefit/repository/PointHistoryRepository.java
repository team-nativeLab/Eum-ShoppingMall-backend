package com.example.shopping.domain.benefit.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.benefit.entity.PointHistory;

public interface PointHistoryRepository extends JpaRepository<PointHistory, Long> {

	Page<PointHistory> findByMemberIdOrderByIdDesc(Long memberId, Pageable pageable);

	Page<PointHistory> findAllByOrderByIdDesc(Pageable pageable);

	/** 잔액을 바꾼다(적립은 양수, 사용·차감은 음수). 잔액이 음수가 되면 바꾸지 않고 0 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update Member m set m.pointBalance = m.pointBalance + :amount
			where m.id = :memberId and m.pointBalance + :amount >= 0
			""")
	int changeBalance(@Param("memberId") Long memberId, @Param("amount") long amount);

	@Query("select m.pointBalance from Member m where m.id = :memberId")
	Long findBalance(@Param("memberId") Long memberId);
}
