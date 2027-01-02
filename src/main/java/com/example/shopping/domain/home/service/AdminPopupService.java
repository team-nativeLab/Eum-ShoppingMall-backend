package com.example.shopping.domain.home.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.example.shopping.domain.home.dto.request.PopupRequest;
import com.example.shopping.domain.home.dto.response.PopupResponse;
import com.example.shopping.domain.home.entity.Popup;
import com.example.shopping.domain.home.entity.PopupDisplayMode;
import com.example.shopping.domain.home.repository.PopupRepository;
import com.example.shopping.domain.product.service.ProductReadCache;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/** 관리자 팝업 관리(#211). 바꾸면 고객 팝업 목록 캐시를 비운다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminPopupService {

	private final PopupRepository popupRepository;
	private final HomeImagePolicy homeImagePolicy;
	private final ProductReadCache readCache;

	/** 숨긴 팝업까지, 정렬 순서대로 */
	public List<PopupResponse.Admin> list() {
		return popupRepository.findAllByOrderBySortOrderAscIdDesc().stream().map(PopupResponse.Admin::from).toList();
	}

	@Transactional
	public PopupResponse.Admin create(PopupRequest request) {
		Popup popup = popupRepository.saveAndFlush(Popup.create(fields(request, null)));
		readCache.invalidateAfterCommit();
		return PopupResponse.Admin.from(popup);
	}

	@Transactional
	public PopupResponse.Admin update(Long popupId, PopupRequest request) {
		Popup popup = find(popupId);
		popup.change(fields(request, popup));
		popupRepository.saveAndFlush(popup);
		readCache.invalidateAfterCommit();
		return PopupResponse.Admin.from(popup);
	}

	@Transactional
	public void delete(Long popupId) {
		popupRepository.delete(find(popupId));
		readCache.invalidateAfterCommit();
	}

	private Popup find(Long popupId) {
		return popupRepository.findById(popupId).orElseThrow(() -> new BusinessException(ErrorCode.POPUP_NOT_FOUND));
	}

	/**
	 * 사진 주소는 앞뒤 공백을 지우고, 비어 있으면 사진 없음(null)이다.
	 *
	 * @param current 수정하는 팝업. 새 팝업이면 null
	 */
	private Popup.Fields fields(PopupRequest request, Popup current) {
		String imageUrl = StringUtils.hasText(request.imageUrl()) ? request.imageUrl().trim() : null;
		if (imageUrl != null) {
			homeImagePolicy.require(imageUrl);
		}
		String title = trimToEmpty(request.title());
		String body = trimToEmpty(request.body());
		if (request.displayMode() == PopupDisplayMode.IMAGE_ONLY && current != null) {
			// 사진만 보이게 바꿔도 글은 지우지 않고 보관한다. 빈 문자열을 보낸 때만 지운다.
			title = request.title() == null ? current.getTitle() : title;
			body = request.body() == null ? current.getBody() : body;
		}
		return new Popup.Fields(title, imageUrl, body, displayMode(request, imageUrl, title, body, current),
				request.visible() == null || request.visible(),
				request.sortOrder() == null ? 0 : request.sortOrder());
	}

	/** 표시 방식을 보내지 않는 이전 관리자 화면의 저장은 내용에 맞는 방식으로 정한다(V71의 기존 팝업 전환과 같은 규칙). */
	private static PopupDisplayMode displayMode(PopupRequest request, String imageUrl, String title, String body,
			Popup current) {
		if (request.displayMode() != null) {
			return request.displayMode();
		}
		if (imageUrl == null) {
			return PopupDisplayMode.IMAGE_WITH_TEXT;
		}
		if (title.isEmpty() && body.isEmpty()) {
			return PopupDisplayMode.IMAGE_ONLY;
		}
		return current == null ? PopupDisplayMode.IMAGE_WITH_TEXT : current.getDisplayMode();
	}

	private static String trimToEmpty(String text) {
		return text == null ? "" : text.trim();
	}
}
