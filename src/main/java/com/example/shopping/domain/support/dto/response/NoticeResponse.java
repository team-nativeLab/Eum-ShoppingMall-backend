package com.example.shopping.domain.support.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.support.entity.Notice;

/**
 * content는 상세 조회에서만 채운다 (목록에서는 null).
 *
 * @param id          공지 ID
 * @param title       제목
 * @param content     내용. 목록에서는 null
 * @param pinned      상단 고정
 * @param createdAt   등록 시각
 * @param publishedAt 게시 시각(#231). 화면의 게시일로 쓴다. 예약 게시한 공지는 예약한 시각, 아니면 등록 시각이다.
 */
public record NoticeResponse(Long id, String title, String content, boolean pinned, LocalDateTime createdAt,
		LocalDateTime publishedAt) {

	public static NoticeResponse summary(Notice notice) {
		return new NoticeResponse(notice.getId(), notice.getTitle(), null, notice.isPinned(), notice.getCreatedAt(),
				notice.displayedAt());
	}

	public static NoticeResponse detail(Notice notice) {
		return new NoticeResponse(notice.getId(), notice.getTitle(), notice.getContent(), notice.isPinned(),
				notice.getCreatedAt(), notice.displayedAt());
	}
}
