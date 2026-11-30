package com.example.shopping.domain.member.identity;

import java.time.LocalDate;

/**
 * 본인인증으로 확인한 사람(#239). 연계 정보(CI)·중복가입 확인 정보(DI)는 저장하지도 들고 다니지도 않는다.
 *
 * @param verificationId 본인인증 ID(프론트가 만들어 포트원에 넘긴 값). 한 번만 쓴다.
 * @param name           인증한 이름
 * @param phone          인증한 휴대폰 번호(숫자만)
 * @param birthDate      생년월일. 제공사가 주지 않으면 null
 */
public record VerifiedIdentity(String verificationId, String name, String phone, LocalDate birthDate) {

	/** 이름 비교용. 공백을 빼고 비교한다. */
	public boolean sameName(String other) {
		return other != null && strip(name).equals(strip(other));
	}

	private static String strip(String value) {
		return value == null ? "" : value.replaceAll("\\s+", "");
	}
}
