package com.example.shopping.domain.home.dto.response;

import java.util.List;

import com.example.shopping.domain.home.dto.HomeLayout;
import com.example.shopping.domain.home.entity.Banner;
import com.example.shopping.domain.product.dto.response.ProductSummaryResponse;

/**
 * 고객 홈. 홈 편성(heroSlides~featuredProducts)은 관리자가 저장한 그대로이고(숨긴 배송·서비스 안내는 뺀다), 저장한 적이 없으면 빈 목록이다.
 * 할인 상품 영역은 따로 없다. 필요하면 GET /api/v1/products?collection=discounted로 채운다.
 *
 * @param banners          노출 중인 배너 (노출 순서대로)
 * @param newProducts      최근 등록된 상품 8개
 * @param heroSlides       히어로 슬라이드
 * @param promoBanners     프로모션 배너
 * @param serviceBenefits  배송·서비스 안내. 관리자가 숨긴 안내는 빠진다.
 * @param featuredProducts 베스트 상품. 관리자가 고른 순서대로, 고객에게 보이는 상품만
 */
public record HomeResponse(List<BannerItem> banners, List<ProductSummaryResponse> newProducts,
		List<HomeLayout.HeroSlide> heroSlides, List<HomeLayout.PromoBanner> promoBanners,
		List<HomeLayout.ServiceBenefit> serviceBenefits, List<ProductSummaryResponse> featuredProducts) {

	/**
	 * 홈 배너 한 장. 배너는 1~3번 칸으로 고정이고(#285), 이미지를 올린 칸만 칸 번호 순서로 나온다.
	 *
	 * @param id       배너 ID
	 * @param slot     칸 번호(1~3). 이미지가 없는 칸은 빠지므로 번호가 건너뛸 수 있다.
	 * @param imageUrl 배너 이미지 주소
	 * @param linkUrl  배너를 눌렀을 때 이동할 주소. 없으면 null
	 */
	public record BannerItem(Long id, int slot, String imageUrl, String linkUrl) {

		public static BannerItem from(Banner banner) {
			return new BannerItem(banner.getId(), banner.getSlot(), banner.getImageUrl(), banner.getLinkUrl());
		}
	}
}
