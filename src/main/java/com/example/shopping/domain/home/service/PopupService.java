package com.example.shopping.domain.home.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.home.dto.response.PopupResponse;
import com.example.shopping.domain.home.repository.PopupRepository;
import com.example.shopping.domain.product.service.ProductReadCache;

import lombok.RequiredArgsConstructor;
import tools.jackson.core.type.TypeReference;

/** 웹 홈 팝업(#211). 홈마다 부르므로 짧게 캐시하고, 관리자가 바꾸면 비운다(AdminPopupService). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PopupService {

	// 응답 항목이 바뀌면 이름도 바꾼다. 배포 직후 이전 형식으로 저장된 목록을 읽지 않게 한다.
	private static final String CACHE_KEY = "popups-v2";
	private static final TypeReference<List<PopupResponse>> POPUP_LIST = new TypeReference<>() {};

	private final PopupRepository popupRepository;
	private final ProductReadCache readCache;

	/** 노출 중인 팝업만, 정렬 순서대로. 같으면 최근 등록한 팝업이 앞 */
	public List<PopupResponse> visible() {
		return readCache.getOrLoad(CACHE_KEY, POPUP_LIST, () -> popupRepository
				.findByVisibleTrueOrderBySortOrderAscIdDesc().stream()
				.map(PopupResponse::from)
				.toList());
	}
}
