package com.example.shopping.domain.home.dto.request;

import java.util.List;
import com.example.shopping.global.validation.ValidationPatterns;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 홈 맨 위 히어로 슬라이드 한 장의 문구와 버튼. 이미지는 같은 요청의 image 파일로 받는다.
 *
 * @param eyebrow     제목 위 작은 문구(예: EVENT, 50자 이하)
 * @param title       대표 문구. 표시할 줄 순서대로(1~3줄, 한 줄 50자 이하)
 * @param description 상세 문구(300자 이하). 줄바꿈(\n)으로 줄을 나눈다. 없으면 빈 문자열
 * @param ctaLabel    버튼 문구(30자 이하). 없으면 "자세히 보기"
 * @param destination 버튼을 누르면 이동할 사이트 안 경로(/로 시작)나 https 주소
 */
public record HeroSlideRequest(
		@NotBlank(message = "상단 문구를 입력해 주세요.")
		@Size(max = 50, message = "상단 문구는 50자 이하여야 합니다.")
		String eyebrow,

		@NotEmpty(message = "대표 문구를 입력해 주세요.")
		@Size(max = 3, message = "대표 문구는 3줄까지입니다.")
		List<@NotBlank(message = "빈 줄은 넣을 수 없습니다.") @Size(max = 50, message = "대표 문구 한 줄은 50자 이하여야 합니다.") String> title,

		@Size(max = 300, message = "상세 문구는 300자 이하여야 합니다.")
		String description,

		@Size(max = 30, message = "버튼 문구는 30자 이하여야 합니다.")
		String ctaLabel,

		@NotBlank(message = "이동 경로를 입력해 주세요.")
		@Size(max = 300, message = "이동 경로는 300자 이하여야 합니다.")
		@Pattern(regexp = ValidationPatterns.INTERNAL_PATH_OR_HTTPS_URL, message = "이동 경로는 /로 시작하는 사이트 안 경로나 https 주소여야 합니다.")
		String destination) {

	/** 버튼 문구를 보내지 않았을 때 */
	public static final String DEFAULT_CTA_LABEL = "자세히 보기";

	public String ctaLabelOrDefault() {
		return ctaLabel == null || ctaLabel.isBlank() ? DEFAULT_CTA_LABEL : ctaLabel;
	}
}
