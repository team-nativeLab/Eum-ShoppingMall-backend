package com.example.shopping.domain.support.dto.request;

import java.time.OffsetDateTime;

import com.example.shopping.global.validation.ValidationPatterns;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 보낸 항목만 수정한다.
 *
 * @param title       제목(200자 이하)
 * @param content     내용(20,000자 이하)
 * @param pinned      상단 고정
 * @param visible     공개 여부
 * @param sortOrder   정렬 순서(0~9999). 작을수록 앞이고, 고정 공지 안팎에서 각각 정렬한다.
 * @param publishedAt 예약 게시 시각(#231). 시간대를 포함한 ISO 8601. 예약을 풀고 바로 게시하려면 지금이나 지난 시각을 보낸다.
 */
public record NoticeUpdateRequest(
		@Pattern(regexp = ValidationPatterns.HAS_TEXT, message = "제목을 입력해 주세요.")
		@Size(max = 200, message = "제목은 200자 이하여야 합니다.")
		String title,

		@Pattern(regexp = ValidationPatterns.HAS_TEXT, message = "내용을 입력해 주세요.")
		@Size(max = 20000, message = "내용은 20000자 이하여야 합니다.")
		String content,

		Boolean pinned,

		Boolean visible,

		@Min(value = 0, message = "정렬 순서는 0 이상이어야 합니다.")
		@Max(value = 9999, message = "정렬 순서는 9999 이하여야 합니다.")
		Integer sortOrder,

		OffsetDateTime publishedAt) {
}
