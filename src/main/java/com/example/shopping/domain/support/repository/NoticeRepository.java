package com.example.shopping.domain.support.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.shopping.domain.support.entity.Notice;

/**
 * 공지는 고정 공지 먼저, 그 안에서는 정렬 순서, 같으면 게시 시각(예약하지 않았으면 등록 시각)이 최근인 순서다.
 * 고객에게는 공개했고 게시 시각이 지난 공지만 보인다(#231).
 */
public interface NoticeRepository extends JpaRepository<Notice, Long> {

	/** 고객 목록, 관리자의 게시 중 목록 */
	@Query(value = """
			select n from Notice n
			where n.visible = true and (n.publishedAt is null or n.publishedAt <= :now)
			order by n.pinned desc, n.sortOrder asc, coalesce(n.publishedAt, n.createdAt) desc, n.id desc
			""", countQuery = """
			select count(n) from Notice n
			where n.visible = true and (n.publishedAt is null or n.publishedAt <= :now)
			""")
	Page<Notice> findPublished(@Param("now") LocalDateTime now, Pageable pageable);

	@Query("""
			select n from Notice n
			where n.id = :id and n.visible = true and (n.publishedAt is null or n.publishedAt <= :now)
			""")
	Optional<Notice> findPublishedById(@Param("id") Long id, @Param("now") LocalDateTime now);

	/** 관리자의 예약 목록: 공개했지만 게시 시각 전 */
	@Query(value = """
			select n from Notice n
			where n.visible = true and n.publishedAt > :now
			order by n.pinned desc, n.sortOrder asc, n.publishedAt desc, n.id desc
			""", countQuery = "select count(n) from Notice n where n.visible = true and n.publishedAt > :now")
	Page<Notice> findScheduled(@Param("now") LocalDateTime now, Pageable pageable);

	/** 관리자의 숨김 목록 */
	@Query(value = """
			select n from Notice n where n.visible = false
			order by n.pinned desc, n.sortOrder asc, coalesce(n.publishedAt, n.createdAt) desc, n.id desc
			""", countQuery = "select count(n) from Notice n where n.visible = false")
	Page<Notice> findHidden(Pageable pageable);

	/** 관리자 전체 목록: 숨김·예약 공지까지 전부(순서는 고객 목록과 같다) */
	@Query(value = """
			select n from Notice n
			order by n.pinned desc, n.sortOrder asc, coalesce(n.publishedAt, n.createdAt) desc, n.id desc
			""", countQuery = "select count(n) from Notice n")
	Page<Notice> findAllForAdmin(Pageable pageable);
}
