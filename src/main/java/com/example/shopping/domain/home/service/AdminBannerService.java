package com.example.shopping.domain.home.service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.example.shopping.domain.home.dto.response.BannerResponse;
import com.example.shopping.domain.home.entity.Banner;
import com.example.shopping.domain.home.repository.BannerRepository;
import com.example.shopping.domain.product.service.ProductReadCache;
import com.example.shopping.domain.upload.service.UploadService;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/** 배너 1~3번 칸 관리(#285). 칸별 이미지 교체만 있다. */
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
	 * 그 칸의 이미지를 올린 파일로 바꾼다. 칸 번호를 먼저 확인해 잘못된 요청의 파일은 저장하지 않는다.
	 * 예전 이미지 파일은 참조 없는 이미지 정리가 지운다.
	 */
	@Transactional
	public BannerResponse changeImage(int slot, MultipartFile file) {
		if (!Banner.isValidSlot(slot)) {
			throw new BusinessException(ErrorCode.BANNER_NOT_FOUND);
		}
		String imageUrl = uploadService.storeImage(file).url();
		Banner banner = bannerRepository.findBySlot(slot).orElse(null);
		if (banner == null) {
			banner = Banner.create(slot, imageUrl);
		} else {
			banner.changeImage(imageUrl);
		}
		// 응답의 수정 시각을 채우려고 바로 반영한다.
		BannerResponse response = BannerResponse.from(bannerRepository.saveAndFlush(banner));
		readCache.invalidateAfterCommit();
		return response;
	}
}
