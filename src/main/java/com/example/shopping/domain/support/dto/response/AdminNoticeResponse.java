package com.example.shopping.domain.support.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.support.entity.Notice;
import com.example.shopping.domain.support.entity.NoticeStatus;

/**
 * 관리자 공지. 숨긴 공지와 예약 공지도 들어 있다.
 *
 * @param id          공지 ID
 * @param title       제목
 * @param content     내용
 * @param pinned      상단 고정
 * @param visible     공개 여부
 * @param createdAt   등록 시각
 * @param updatedAt   마지막 수정 시각
 * @param sortOrder   정렬 순서. 작을수록 앞이고, 고정 공지 안팎에서 각각 정렬한다.
 * @param publishedAt 예약 게시 시각(#231, 서버 시간). 예약하지 않았으면 null(등록하자마자 게시)
 * @param status      게시 상태(#231). PUBLISHED(게시 중), SCHEDULED(예약, 게시 시각 전), HIDDEN(숨김)
 */
public record AdminNoticeResponse(Long id, String title, String content, boolean pinned, boolean visible,
		LocalDateTime createdAt, LocalDateTime updatedAt, int sortOrder, LocalDateTime publishedAt,
		NoticeStatus status) {

	public static AdminNoticeResponse of(Notice notice, LocalDateTime now) {
		return new AdminNoticeResponse(notice.getId(), notice.getTitle(), notice.getContent(), notice.isPinned(),
				notice.isVisible(), notice.getCreatedAt(), notice.getUpdatedAt(), notice.getSortOrder(),
				notice.getPublishedAt(), notice.statusAt(now));
	}
}
