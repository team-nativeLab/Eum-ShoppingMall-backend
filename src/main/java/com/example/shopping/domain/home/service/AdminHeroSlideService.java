package com.example.shopping.domain.home.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.example.shopping.domain.home.dto.HomeLayout;
import com.example.shopping.domain.home.dto.HomeLayout.HeroSlide;
import com.example.shopping.domain.home.dto.request.HeroSlideRequest;
import com.example.shopping.domain.home.entity.SiteSetting;
import com.example.shopping.domain.product.service.ProductReadCache;
import com.example.shopping.domain.upload.service.UploadService;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import lombok.RequiredArgsConstructor;

/**
 * 홈 맨 위 히어로 슬라이드를 한 장씩 관리한다. 홈 편성(heroSlides)의 같은 목록을 고치므로 PUT /api/v1/admin/home과 함께 쓸 수 있다.
 * 이미지는 파일로 받아 서버가 저장한다. 순서는 등록한 순서이고 바꿀 때는 홈 편성 저장으로 바꾼다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminHeroSlideService {

	/** 히어로 슬라이드 한도(홈 편성 검사와 같다) */
	public static final int MAX_SLIDES = 5;

	private final SiteSettingStore siteSettingStore;
	private final UploadService uploadService;
	private final ProductReadCache readCache;

	public List<HeroSlide> getAll() {
		return layout().heroSlides();
	}

	/** 맨 뒤에 붙인다. 한도를 먼저 확인해 넘치면 파일을 저장하지 않는다. */
	@Transactional
	public HeroSlide create(HeroSlideRequest request, MultipartFile image) {
		HomeLayout layout = layout();
		if (layout.heroSlides().size() >= MAX_SLIDES) {
			throw new BusinessException(ErrorCode.HERO_SLIDE_LIMIT_EXCEEDED);
		}
		String imageUrl = uploadService.storeImage(image).url();
		HeroSlide slide = toSlide(newId(), request, imageUrl, List.of(), null);
		List<HeroSlide> slides = new ArrayList<>(layout.heroSlides());
		slides.add(slide);
		save(layout, slides);
		return slide;
	}

	/**
	 * 문구·버튼을 바꾸고, 이미지 파일을 보냈으면 이미지도 바꾼다. 세로 문구·보조 링크(홈 편성에서만 정한다)는 그대로 둔다.
	 *
	 * @param image 새 이미지. null이면 이미지는 그대로
	 */
	@Transactional
	public HeroSlide update(String slideId, HeroSlideRequest request, MultipartFile image) {
		HomeLayout layout = layout();
		int index = indexOf(layout, slideId);
		HeroSlide current = layout.heroSlides().get(index);
		String imageUrl = image != null && !image.isEmpty() ? uploadService.storeImage(image).url() : current.imageUrl();
		HeroSlide slide = toSlide(slideId, request, imageUrl, current.tagline(), current.secondaryCta());
		List<HeroSlide> slides = new ArrayList<>(layout.heroSlides());
		slides.set(index, slide);
		save(layout, slides);
		return slide;
	}

	@Transactional
	public void delete(String slideId) {
		HomeLayout layout = layout();
		List<HeroSlide> slides = new ArrayList<>(layout.heroSlides());
		slides.remove(indexOf(layout, slideId));
		save(layout, slides);
	}

	private HomeLayout layout() {
		return siteSettingStore.find(SiteSetting.HOME_LAYOUT, HomeLayout.class).orElseGet(HomeLayout::empty);
	}

	private void save(HomeLayout layout, List<HeroSlide> slides) {
		siteSettingStore.save(SiteSetting.HOME_LAYOUT, layout.withHeroSlides(List.copyOf(slides)));
		readCache.invalidateAfterCommit();
	}

	private static int indexOf(HomeLayout layout, String slideId) {
		List<HeroSlide> slides = layout.heroSlides();
		for (int i = 0; i < slides.size(); i++) {
			if (slides.get(i).id().equals(slideId)) {
				return i;
			}
		}
		throw new BusinessException(ErrorCode.HERO_SLIDE_NOT_FOUND);
	}

	private static HeroSlide toSlide(String id, HeroSlideRequest request, String imageUrl, List<String> tagline,
			HomeLayout.Link secondaryCta) {
		return new HeroSlide(id, request.eyebrow(), List.copyOf(request.title()), request.description(), tagline,
				imageUrl, request.destination(), request.ctaLabelOrDefault(), secondaryCta);
	}

	/** 홈 편성 항목 ID 규칙(영문·숫자·-·_ 50자 이내)에 맞는 새 ID */
	private static String newId() {
		return "hero-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
	}
}
