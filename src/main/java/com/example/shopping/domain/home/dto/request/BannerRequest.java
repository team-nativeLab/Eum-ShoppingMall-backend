package com.example.shopping.domain.home.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 배너 한 칸의 문구(#285). 이미지는 같은 요청의 image 파일로 받는다.
 *
 * @param title       대표 문구(100자 이하). 줄바꿈(\n)으로 줄을 나눈다.
 * @param description 상세 문구(300자 이하). 줄바꿈(\n)으로 줄을 나눈다. 없으면 빈 문자열로 저장한다.
 */
public record BannerRequest(
		@NotBlank(message = "대표 문구를 입력해 주세요.")
		@Size(max = 100, message = "대표 문구는 100자 이하여야 합니다.")
		String title,

		@Size(max = 300, message = "상세 문구는 300자 이하여야 합니다.")
		String description) {
}
