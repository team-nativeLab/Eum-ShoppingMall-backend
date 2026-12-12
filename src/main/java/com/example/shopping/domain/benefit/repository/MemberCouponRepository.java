package com.example.shopping.domain.benefit.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.benefit.entity.MemberCoupon;

public interface MemberCouponRepository extends JpaRepository<MemberCoupon, Long> {

	@EntityGraph(attributePaths = "coupon")
	List<MemberCoupon> findByMemberIdOrderByIdDesc(Long memberId);

	@EntityGraph(attributePaths = "coupon")
	Optional<MemberCoupon> findByIdAndMemberId(Long id, Long memberId);

	boolean existsByCouponId(Long couponId);

	boolean existsByMemberIdAndCouponId(Long memberId, Long couponId);

	@Query("select mc.coupon.id from MemberCoupon mc where mc.memberId = :memberId")
	Set<Long> findCouponIdsByMemberId(@Param("memberId") Long memberId);

	/** 이 쿠폰을 이미 받은 회원 중 memberIds에 있는 회원 */
	@Query("select mc.memberId from MemberCoupon mc where mc.coupon.id = :couponId and mc.memberId in :memberIds")
	Set<Long> findMemberIdsByCouponIdAndMemberIdIn(@Param("couponId") Long couponId,
			@Param("memberIds") Collection<Long> memberIds);

	/** 쿠폰별로 주문에 쓴 수. 결과는 {쿠폰 ID, 수} */
	@Query("""
			select mc.coupon.id, count(mc) from MemberCoupon mc
			where mc.coupon.id in :couponIds and mc.usedAt is not null
			group by mc.coupon.id
			""")
	List<Object[]> countUsedByCouponIds(@Param("couponIds") Collection<Long> couponIds);

	/** 주문에 쓴다. 이미 썼거나 남의 쿠폰이면 0 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			update MemberCoupon mc set mc.usedAt = :now, mc.usedOrderId = :orderId
			where mc.id = :id and mc.memberId = :memberId and mc.usedAt is null
			""")
	int use(@Param("id") Long id, @Param("memberId") Long memberId, @Param("orderId") Long orderId,
			@Param("now") LocalDateTime now);

	/** 그 주문에 쓴 쿠폰을 되돌린다. 이미 되돌렸으면 0 */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("update MemberCoupon mc set mc.usedAt = null, mc.usedOrderId = null where mc.usedOrderId = :orderId")
	int restoreByOrderId(@Param("orderId") Long orderId);
}
