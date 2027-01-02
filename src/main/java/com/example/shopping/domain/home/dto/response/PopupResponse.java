package com.example.shopping.domain.home.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.home.entity.Popup;
import com.example.shopping.domain.home.entity.PopupDisplayMode;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 웹 홈 팝업(#211). 관리자가 입력한 글이라 화면에서 텍스트로만 그린다.
 *
 * @param id          팝업 ID
 * @param title       팝업 제목. 입력하지 않았으면 빈 문자열
 * @param imageUrl    사진이 없으면 null. displayMode가 IMAGE_ONLY면 항상 있다.
 * @param body        팝업 본문. 입력하지 않았으면 빈 문자열
 * @param displayMode 표시 방식(#313). IMAGE_ONLY면 사진만 그리고, 보관 중인 title·body가 있어도 화면에 그리지 않는다.
 *                    IMAGE_WITH_TEXT면 title·body를 함께 그리고 사진은 있을 때만 그린다.
 */
public record PopupResponse(Long id, String title, String imageUrl, String body, PopupDisplayMode displayMode) {

	public static PopupResponse from(Popup popup) {
		return new PopupResponse(popup.getId(), popup.getTitle(), popup.getImageUrl(), popup.getBody(),
				popup.getDisplayMode());
	}

	/**
	 * 관리자 팝업. 숨긴 팝업도 들어 있다.
	 *
	 * @param id        팝업 ID
	 * @param title     팝업 제목. 입력하지 않았으면 빈 문자열
	 * @param imageUrl  사진 주소. 없으면 null
	 * @param body      팝업 본문. 입력하지 않았으면 빈 문자열
	 * @param displayMode 표시 방식(#313). IMAGE_ONLY(사진만, title·body는 보관만 한다), IMAGE_WITH_TEXT(글 포함)
	 * @param visible   고객 화면에 보이는지
	 * @param sortOrder 정렬 순서. 작을수록 앞
	 * @param updatedAt 마지막 수정 시각
	 */
	@Schema(name = "PopupAdminResponse")
	public record Admin(Long id, String title, String imageUrl, String body, PopupDisplayMode displayMode,
			boolean visible, int sortOrder, LocalDateTime updatedAt) {

		public static Admin from(Popup popup) {
			return new Admin(popup.getId(), popup.getTitle(), popup.getImageUrl(), popup.getBody(),
					popup.getDisplayMode(), popup.isVisible(), popup.getSortOrder(), popup.getUpdatedAt());
		}
	}
}
