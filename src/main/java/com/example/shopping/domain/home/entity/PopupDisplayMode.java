package com.example.shopping.domain.home.entity;

/** 팝업 표시 방식(#313) */
public enum PopupDisplayMode {
	/** 사진만 보여 준다. 저장된 제목·본문은 화면에 그리지 않는다. 사진이 꼭 있어야 한다. */
	IMAGE_ONLY,
	/** 제목·본문을 함께 보여 준다. 사진은 없어도 된다. */
	IMAGE_WITH_TEXT
}
