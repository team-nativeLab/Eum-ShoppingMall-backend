package com.example.shopping.domain.support.entity;

/** 관리자에게 보여 주는 공지 게시 상태(#231). 저장하지 않고 공개 여부와 게시 시각, 현재 시각으로 정한다. */
public enum NoticeStatus {
	/** 게시 중: 공개이고 게시 시각이 없거나 지났다. 고객 화면에 보인다. */
	PUBLISHED,
	/** 예약: 공개이지만 게시 시각 전이다. 그 시각이 되면 고객 화면에 보인다. */
	SCHEDULED,
	/** 숨김: 비공개 */
	HIDDEN
}
