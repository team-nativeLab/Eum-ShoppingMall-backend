package com.example.shopping.domain.member.dto.response;

import com.example.shopping.domain.member.entity.MemberRole;

/**
 * 웹 로그인 결과(#252). 회원과 관리자가 같은 로그인을 쓰고, role로 화면을 나눈다.
 * <ul>
 * <li>회원(USER): accessToken을 주고 Refresh 토큰은 쿠키 refresh_token(Path=/api/v1/auth)으로 준다.</li>
 * <li>관리자(ADMIN·SUPER_ADMIN): accessToken을 주고 Refresh 토큰은 관리자 쿠키 admin_refresh_token(Path=/api/v1/admin/auth)으로
 * 준다. 재발급·로그아웃은 POST /api/v1/admin/auth/refresh·logout이고, 30분 미사용·8시간이면 세션이 끝난다.</li>
 * <li>관리자 OTP는 보류 중이다(ADMIN_MFA_REQUIRED=false). 켜면 관리자는 accessToken 대신 mfaRequired=true와 mfaToken을 받고,
 * POST /api/v1/admin/auth/mfa/verify(처음이면 /mfa/setup부터)에서 토큰을 받는다.</li>
 * </ul>
 *
 * @param role              로그인한 계정의 권한. USER면 쇼핑 화면, ADMIN·SUPER_ADMIN이면 관리자 화면으로 보낸다.
 * @param accessToken       Access 토큰. Authorization: Bearer 헤더로 보낸다. OTP를 요구하면 null
 * @param expiresIn         Access 토큰을 쓸 수 있는 시간(초). OTP를 요구하면 null
 * @param mfaRequired       관리자 OTP 확인이 필요한지. true면 mfaToken으로 /api/v1/admin/auth/mfa/verify를 부른다.
 * @param mfaSetupRequired  OTP를 아직 등록하지 않았는지. true면 /api/v1/admin/auth/mfa/setup으로 등록 값을 먼저 받는다.
 * @param mfaToken          OTP 단계에 쓰는 토큰(5분, 1회용). OTP를 요구하지 않으면 null
 * @param mfaTokenExpiresIn mfaToken을 쓸 수 있는 시간(초). OTP를 요구하지 않으면 null
 */
public record WebLoginResponse(
		MemberRole role,
		String accessToken,
		Long expiresIn,
		boolean mfaRequired,
		boolean mfaSetupRequired,
		String mfaToken,
		Long mfaTokenExpiresIn) {

	public static WebLoginResponse authenticated(MemberRole role, String accessToken, long expiresIn) {
		return new WebLoginResponse(role, accessToken, expiresIn, false, false, null, null);
	}

	public static WebLoginResponse mfa(MemberRole role, String mfaToken, long expiresIn, boolean setupRequired) {
		return new WebLoginResponse(role, null, null, true, setupRequired, mfaToken, expiresIn);
	}
}
