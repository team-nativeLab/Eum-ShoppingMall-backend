package com.example.shopping.domain.wishlist.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.product.entity.ProductStatus;
import com.example.shopping.domain.wishlist.entity.WishlistItem;

public interface WishlistItemRepository extends JpaRepository<WishlistItem, Long> {

	boolean existsByMemberIdAndProductId(Long memberId, Long productId);

	long countByMemberId(Long memberId);

	/** 고객에게 보이는 상품의 찜만. 숨김·삭제된 상품의 찜은 행은 남기되 목록에서 뺀다. */
	@Query(value = """
			select w from WishlistItem w, Product p
			where p.id = w.productId and w.memberId = :memberId and p.status in :statuses
			order by w.id desc
			""", countQuery = """
			select count(w) from WishlistItem w, Product p
			where p.id = w.productId and w.memberId = :memberId and p.status in :statuses
			""")
	Page<WishlistItem> findVisible(@Param("memberId") Long memberId,
			@Param("statuses") Collection<ProductStatus> statuses, Pageable pageable);

	@Query("""
			select w.productId from WishlistItem w, Product p
			where p.id = w.productId and w.memberId = :memberId and p.status in :statuses
			order by w.id desc
			""")
	List<Long> findVisibleProductIds(@Param("memberId") Long memberId,
			@Param("statuses") Collection<ProductStatus> statuses);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from WishlistItem w where w.memberId = :memberId and w.productId = :productId")
	int deleteByMemberIdAndProductId(@Param("memberId") Long memberId, @Param("productId") Long productId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from WishlistItem w where w.memberId = :memberId")
	int deleteAllByMemberId(@Param("memberId") Long memberId);
}
