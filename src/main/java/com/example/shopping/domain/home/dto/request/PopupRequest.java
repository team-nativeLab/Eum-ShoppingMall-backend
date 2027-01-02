package com.example.shopping.domain.home.dto.request;

import com.example.shopping.domain.home.entity.PopupDisplayMode;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * 팝업 등록·수정(#211). 수정도 모든 값을 보낸다. 사진이 있으면 제목과 본문을 빼도 되고, 빠진 값은 빈 문자열로 저장한다(#307).
 *
 * @param title     팝업 제목(100자 이하). 사진이 없으면 필수. displayMode가 IMAGE_ONLY일 때 빼거나 null로 보내면 저장된 제목을 그대로 보관한다.
 * @param imageUrl  업로드 API가 돌려준 주소나 웹의 정적 이미지(/assets/...). 사진이 없으면 null이나 빈 문자열
 * @param body      팝업 본문(2,000자 이하). 사진이 없으면 필수. 화면은 텍스트로만 그린다. IMAGE_ONLY일 때 빼면 제목처럼 그대로 보관한다.
 * @param visible   웹에 띄울지. 없으면 true
 * @param sortOrder 작을수록 앞. 같으면 최근 등록한 팝업이 앞이다. 없으면 0
 * @param displayMode 표시 방식(#313). IMAGE_ONLY(사진만, imageUrl 필수), IMAGE_WITH_TEXT(글 포함). 보내지 않으면 등록은 사진만 있고
 *                    title·body가 모두 비었을 때 IMAGE_ONLY, 아니면 IMAGE_WITH_TEXT이고, 수정은 지금 값을 유지한다
 *                    (사진을 지우면 IMAGE_WITH_TEXT, 글을 모두 지우면 IMAGE_ONLY).
 */
@PopupTextOrImage
public record PopupRequest(
		@Size(max = 100, message = "팝업 제목은 100자 이하여야 합니다.")
		String title,

		@Size(max = 500, message = "사진 주소가 너무 깁니다.")
		String imageUrl,

		@Size(max = 2000, message = "팝업 내용은 2,000자 이하여야 합니다.")
		String body,

		Boolean visible,

		@Min(value = 0, message = "정렬 순서는 0 이상이어야 합니다.")
		@Max(value = 9999, message = "정렬 순서는 9999 이하여야 합니다.")
		Integer sortOrder,

		PopupDisplayMode displayMode) {
}
