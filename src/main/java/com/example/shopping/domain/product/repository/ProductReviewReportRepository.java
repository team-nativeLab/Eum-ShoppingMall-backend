package com.example.shopping.domain.product.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.product.entity.ProductReviewReport;
import com.example.shopping.domain.product.entity.ReviewReportStatus;

public interface ProductReviewReportRepository extends JpaRepository<ProductReviewReport, Long> {

	boolean existsByReviewIdAndReporterId(Long reviewId, Long reporterId);

	/** 관리자 목록. 처리 상태로 거를 수 있다. 정렬은 Pageable이 정한다. */
	@Query("select r from ProductReviewReport r where (:status is null or r.status = :status)")
	Page<ProductReviewReport> search(@Param("status") ReviewReportStatus status, Pageable pageable);
}
