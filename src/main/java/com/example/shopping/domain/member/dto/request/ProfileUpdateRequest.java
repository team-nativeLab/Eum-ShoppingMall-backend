package com.example.shopping.domain.member.dto.request;

import com.example.shopping.global.validation.ValidationPatterns;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 내 정보 수정. 이름(name)만 받는다. 연락처(phone)를 보내면 저장하지 않고 400(PROFILE_PHONE_NOT_EDITABLE)이다.
 * 연락처 변경과 본인인증은 이 API에서 제공하지 않는다(2026-12-01 결정, 웹은 연락처 입력을 뺐다).
 *
 * @param name  이름(50자 이하). 생략하면 그대로
 * @param phone 받지 않는 항목. 예전 화면이 보내면 거절하려고 읽기만 한다(API 문서에는 보이지 않는다).
 */
public record ProfileUpdateRequest(
		@Pattern(regexp = ValidationPatterns.HAS_TEXT, message = "이름을 입력해 주세요.")
		@Size(max = 50, message = "이름은 50자 이하여야 합니다.")
		String name,

		@Schema(hidden = true)
		String phone) {
}
