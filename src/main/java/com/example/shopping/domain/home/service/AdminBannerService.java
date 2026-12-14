package com.example.shopping.domain.home.service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.example.shopping.domain.home.dto.request.BannerRequest;
import com.example.shopping.domain.home.dto.response.BannerResponse;
import com.example.shopping.domain.home.entity.Banner;
import com.example.shopping.domain.home.repository.BannerRepository;
import com.example.shopping.domain.product.service.ProductReadCache;
import com.example.shopping.domain.upload.service.UploadService;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/** 배너 1~3번 칸 관리(#285). 칸별 이미지·대표 문구·상세 문구 수정만 있다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminBannerService {

	private final BannerRepository bannerRepository;
	private final ProductReadCache readCache;
	private final UploadService uploadService;

	/** 1~3번 칸을 순서대로. 이미지를 올리지 않은 칸도 빈 칸으로 넣는다. */
	public List<BannerResponse> getAll() {
		Map<Integer, Banner> bySlot = bannerRepository.findAllByOrderBySlotAsc().stream()
				.collect(Collectors.toMap(Banner::getSlot, Function.identity()));
		return IntStream.rangeClosed(1, Banner.SLOT_COUNT)
				.mapToObj(slot -> bySlot.containsKey(slot) ? BannerResponse.from(bySlot.get(slot))
						: BannerResponse.empty(slot))
				.toList();
	}

	/**
	 * 그 칸의 문구를 바꾸고, 이미지 파일을 보냈으면 이미지도 바꾼다. 이미지가 없는 칸은 파일이 있어야 한다.
	 * 칸 번호와 이미지 필요 여부를 먼저 확인해 잘못된 요청의 파일은 저장하지 않는다. 예전 이미지 파일은 참조 없는 이미지 정리가 지운다.
	 *
	 * @param image 새 이미지. null이면 이미지는 그대로
	 */
	@Transactional
	public BannerResponse update(int slot, BannerRequest request, MultipartFile image) {
		if (!Banner.isValidSlot(slot)) {
			throw new BusinessException(ErrorCode.BANNER_NOT_FOUND);
		}
		Banner banner = bannerRepository.findBySlot(slot).orElse(null);
		boolean hasImage = image != null && !image.isEmpty();
		if (banner == null && !hasImage) {
			throw new BusinessException(ErrorCode.BANNER_IMAGE_REQUIRED);
		}
		String imageUrl = hasImage ? uploadService.storeImage(image).url() : null;
		if (banner == null) {
			banner = Banner.create(slot, imageUrl, request.title(), request.description());
		} else {
			banner.changeText(request.title(), request.description());
			if (imageUrl != null) {
				banner.changeImage(imageUrl);
			}
		}
		// 응답의 수정 시각을 채우려고 바로 반영한다.
		BannerResponse response = BannerResponse.from(bannerRepository.saveAndFlush(banner));
		readCache.invalidateAfterCommit();
		return response;
	}
}
