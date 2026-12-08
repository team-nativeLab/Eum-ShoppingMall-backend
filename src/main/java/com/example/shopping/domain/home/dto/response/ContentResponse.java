package com.example.shopping.domain.home.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.home.entity.SiteContent;

/**
 * 고정 콘텐츠(회사소개, 이용약관, 개인정보 처리방침 본문). 관리자가 아직 등록하지 않았으면 title·body는 빈 문자열, updatedAt은 null이다.
 *
 * @param code      콘텐츠 코드(company, terms, privacy-policy)
 * @param title     제목. 등록 전이면 빈 문자열
 * @param body      평문 본문. 등록 전이면 빈 문자열
 * @param updatedAt 마지막 수정 시각. 등록 전이면 null
 */
public record ContentResponse(String code, String title, String body, LocalDateTime updatedAt) {

	public static ContentResponse from(SiteContent content) {
		return new ContentResponse(content.getCode(), content.getTitle(), content.getBody(), content.getUpdatedAt());
	}

	/** 아직 등록하지 않은 콘텐츠 */
	public static ContentResponse empty(String code) {
		return new ContentResponse(code, "", "", null);
	}
}
