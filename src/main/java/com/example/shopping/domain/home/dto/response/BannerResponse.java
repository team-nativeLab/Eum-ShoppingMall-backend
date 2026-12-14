package com.example.shopping.domain.home.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.home.entity.Banner;

/**
 * 관리자 배너 칸(#285). 1~3번 칸이 늘 세 개 있다.
 *
 * @param slot      칸 번호(1~3). 고객 홈 banners에 이 순서로 나온다.
 * @param imageUrl    배너 이미지 주소. 아직 이미지를 올리지 않은 칸이면 null(고객 홈에 나오지 않는다)
 * @param title       대표 문구. 줄바꿈(\n)으로 줄을 나눈다. 빈 칸이면 빈 문자열
 * @param description 상세 문구. 줄바꿈(\n)으로 줄을 나눈다. 없으면 빈 문자열
 * @param updatedAt   마지막으로 바꾼 시각. 이미지가 없는 칸이면 null
 */
public record BannerResponse(int slot, String imageUrl, String title, String description, LocalDateTime updatedAt) {

	public static BannerResponse from(Banner banner) {
		return new BannerResponse(banner.getSlot(), banner.getImageUrl(), banner.getTitle(), banner.getDescription(),
				banner.getUpdatedAt());
	}

	/** 아직 이미지를 올리지 않은 칸 */
	public static BannerResponse empty(int slot) {
		return new BannerResponse(slot, null, "", "", null);
	}
}
