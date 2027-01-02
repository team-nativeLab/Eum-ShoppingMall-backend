package com.example.shopping.domain.product.repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.product.entity.Product;
import com.example.shopping.domain.product.entity.ProductStatus;
import com.example.shopping.domain.upload.service.ImageReferences;

public interface ProductRepository extends JpaRepository<Product, Long>, ProductSearchRepository, ImageReferences {

	/** 참조 없는 이미지 정리용(대표 이미지, 상세 갤러리, 옵션 사진). 삭제 처리된 상품도 행이 남아 있으므로 그 이미지도 지우지 않는다. */
	@Override
	default List<String> findAllImageUrls() {
		List<String> urls = new ArrayList<>(findAllMainImageUrls());
		urls.addAll(findAllGalleryImageUrls());
		urls.addAll(findAllSkuImageUrls());
		return urls;
	}

	@Query("select distinct p.imageUrl from Product p where p.imageUrl is not null")
	List<String> findAllMainImageUrls();

	@Query("select distinct i.url from Product p join p.images i")
	List<String> findAllGalleryImageUrls();

	/** 판매를 멈춘 옵션의 사진도 들어 있다. */
	@Query("select distinct s.imageUrl from ProductSku s where s.imageUrl is not null")
	List<String> findAllSkuImageUrls();

	/** 발주처를 쓰는 상품(삭제 처리된 상품 포함)이 있는지 */
	boolean existsBySupplierId(Long supplierId);

	boolean existsByProductCode(String productCode);

	boolean existsByProductCodeAndIdNot(String productCode, Long id);

	/**
	 * 관리자용 검색. 카테고리·검색어는 선택 조건이며 넘겨준 상태의 상품만 조회한다.
	 * namePattern은 LikePatterns로 만든 LIKE 패턴이다. 검색어의 %·_를 글자 그대로 찾도록 이스케이프한다.
	 */
	@Query("""
			select p from Product p
			where p.status in :statuses
			  and (:categoryId is null or p.category.id = :categoryId)
			  and (:namePattern is null or p.name like :namePattern escape '\\')
			""")
	Page<Product> search(@Param("statuses") Collection<ProductStatus> statuses, @Param("categoryId") Long categoryId,
			@Param("namePattern") String namePattern, Pageable pageable);

	/** 홈 화면의 신상품 */
	List<Product> findTop8ByStatusInOrderByIdDesc(Collection<ProductStatus> statuses);

	boolean existsByCategoryIdAndStatusNot(Long categoryId, ProductStatus status);

	/** 카테고리마다 그 카테고리에 바로 속한 상품 수(#283). {카테고리 ID, 상품 수}. 상품이 없는 카테고리는 빠진다. */
	@Query("""
			select p.category.id, count(p) from Product p
			where p.status in :statuses
			group by p.category.id
			""")
	List<Object[]> countByCategory(@Param("statuses") Collection<ProductStatus> statuses);

	/**
	 * 옵션이 속한 상품의 누적 판매 수량을 더한다(결제 완료). 주문 취소 때는 음수를 넘겨 뺀다.
	 * 어긋난 데이터가 있어도 0 아래로는 내려가지 않게 한다.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update Product p
			set p.salesCount = case when p.salesCount + :quantity < 0 then 0 else p.salesCount + :quantity end
			where p.id = (select s.product.id from ProductSku s where s.id = :skuId)
			""")
	int addSalesCount(@Param("skuId") Long skuId, @Param("quantity") long quantity);

	/** 카테고리를 지우기 전에, 그 카테고리에 남아 있는 소프트 삭제 상품의 연결을 끊는다. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update Product p set p.category = null
			where p.category.id = :categoryId
			  and p.status = com.example.shopping.domain.product.entity.ProductStatus.DELETED
			""")
	int detachDeletedProductsFromCategory(@Param("categoryId") Long categoryId);

	/**
	 * 보이는 리뷰 수와 별점 합계를 바꾼다. 리뷰를 쓰거나 다시 보이면 더하고, 숨기면 음수를 넘겨 뺀다.
	 * 동시에 여러 리뷰가 들어와도 값이 어긋나지 않도록 한 쿼리로 바꾸고, 0 아래로는 내려가지 않게 한다.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update Product p
			set p.reviewCount = case when p.reviewCount + :countDelta < 0 then 0 else p.reviewCount + :countDelta end,
			    p.ratingSum = case when p.ratingSum + :ratingDelta < 0 then 0 else p.ratingSum + :ratingDelta end
			where p.id = :productId
			""")
	int adjustReviewStats(@Param("productId") Long productId, @Param("countDelta") int countDelta,
			@Param("ratingDelta") int ratingDelta);

	/** 브랜드 이름을 바꿀 때 이전 이름을 쓰던 상품의 브랜드도 바꾼다(삭제된 상품 포함). */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update Product p set p.brand = :newName where p.brand = :oldName")
	int renameBrand(@Param("oldName") String oldName, @Param("newName") String newName);

	/** 홈 편성의 베스트 목록에 있는 상품을 베스트로 지정한다(#219). */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update Product p set p.featured = true where p.featured = false and p.id in :ids")
	int markFeatured(@Param("ids") Collection<Long> ids);

	/** 홈 편성의 베스트 목록에 없는 상품의 베스트 지정을 푼다(#219). */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update Product p set p.featured = false where p.featured = true and p.id not in :ids")
	int unmarkFeaturedExcept(@Param("ids") Collection<Long> ids);

	/** 홈 편성의 베스트 목록이 비었을 때 모든 상품의 베스트 지정을 푼다(#219). */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update Product p set p.featured = false where p.featured = true")
	int unmarkAllFeatured();
}
