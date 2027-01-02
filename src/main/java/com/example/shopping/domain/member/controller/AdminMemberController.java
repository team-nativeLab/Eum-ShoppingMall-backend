package com.example.shopping.domain.member.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import com.example.shopping.domain.member.dto.response.AdminMemberDetailResponse;
import com.example.shopping.domain.member.dto.request.AdminBusinessReviewRequest;
import com.example.shopping.domain.member.dto.request.AdminMemberRoleUpdateRequest;
import com.example.shopping.domain.member.dto.request.AdminMemberStatusUpdateRequest;
import com.example.shopping.domain.member.dto.response.AdminMemberSummaryResponse;
import com.example.shopping.domain.member.entity.BusinessStatus;
import com.example.shopping.domain.member.entity.MemberStatus;
import com.example.shopping.domain.member.service.AdminMemberService;
import com.example.shopping.domain.member.service.AdminMfaService;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.security.CurrentMember;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/** 관리자 회원 관리(조회, 권한 변경, 정지·해제, 사업자 회원 승인, OTP 초기화). 개인정보가 보이는 조회는 감사 로그에 남는다. */
@Tag(name = "회원 관리")
@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class AdminMemberController {

	private final AdminMemberService adminMemberService;
	private final AdminMfaService adminMfaService;

	/**
	 * ADM-012 회원 목록 (?keyword=로 이메일·이름·회원 ID 검색, ?status=로 상태별 목록. 탈퇴 회원 탭은 status=WITHDRAWN)
	 *
	 * @param keyword 이메일이나 이름에 들어간 글자, 또는 회원 ID(전체가 정확히 같을 때만, 예: 10023). 숫자를 보내면 그 숫자가 이메일·이름에 들어간 회원도 함께 나온다.
	 * @param status  이 상태의 회원만(#231). ACTIVE(정상), SUSPENDED(정지), WITHDRAWN(탈퇴). 없으면 모두
	 * @param businessStatus 이 사업자 회원 신청 상태의 회원만(#283). PENDING(확인 중), APPROVED(승인), REJECTED(반려). 없으면 모두
	 */
	@GetMapping
	public ApiResponse<PageResponse<AdminMemberSummaryResponse>> users(
			@RequestParam(required = false) String keyword,
			@RequestParam(required = false) MemberStatus status,
			@RequestParam(required = false) BusinessStatus businessStatus,
			@PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
		return ApiResponse.ok(adminMemberService.search(keyword, status, businessStatus, pageable));
	}

	/**
	 * ADM-013 회원 상세 + 최근 주문 이력
	 *
	 * @param userId 회원 ID
	 */
	@GetMapping("/{userId}")
	public ApiResponse<AdminMemberDetailResponse> user(@PathVariable Long userId) {
		return ApiResponse.ok(adminMemberService.getDetail(userId));
	}

	/**
	 * SUPER_ADMIN만 USER↔ADMIN으로 역할을 바꿀 수 있다(서버가 호출한 관리자의 역할을 확인한다). SUPER_ADMIN은 역할 변경 대상으로 받지 않으므로
	 * 마지막 SUPER_ADMIN도 강등·변경될 수 없다. 역할 변경(200)과 권한 없는 시도(403)는 감사 로그에 actor·target·시각·결과(응답 코드)를
	 * 남긴다. 자기 자신 대상(400)·없는 대상(404) 같은 입력 오류는 다른 관리자 API처럼 감사 로그에 남기지 않는다.
	 * 역할을 바꾸면 대상의 모든 로그인(Refresh 토큰)을 끊는다.
	 * 인증이 없으면 401, ADMIN이 부르거나 SUPER_ADMIN·탈퇴 회원이 대상이면 403(FORBIDDEN), 자기 자신이 대상이면
	 * 400(SELF_ROLE_CHANGE_NOT_ALLOWED), 대상이 없으면 404, 정지한 회원을 ADMIN으로 바꾸면 403(ACCOUNT_SUSPENDED)이다.
	 *
	 * @param userId 회원 ID
	 */
	@PatchMapping("/{userId}/role")
	@ApiErrorCodes({ ErrorCode.FORBIDDEN, ErrorCode.SELF_ROLE_CHANGE_NOT_ALLOWED, ErrorCode.MEMBER_NOT_FOUND,
			ErrorCode.ACCOUNT_SUSPENDED })
	public ApiResponse<AdminMemberDetailResponse> changeRole(@AuthenticationPrincipal Jwt jwt,
			@PathVariable Long userId, @Valid @RequestBody AdminMemberRoleUpdateRequest request) {
		return ApiResponse.ok(adminMemberService.changeRole(CurrentMember.id(jwt), userId, request.role()));
	}

	/**
	 * SUPER_ADMIN만 다른 ADMIN의 MFA를 초기화한다. 자기 자신과 USER·SUPER_ADMIN 대상은 금지한다.
	 * MFA 비밀 키와 대기 로그인 challenge를 지우고 모든 Refresh 토큰과 기존 Access 세션을 무효화한다.
	 * ADMIN_MFA_REQUIRED=true이면 다음 로그인에서 MFA 재등록을 요구하고, false이면 전역 설정대로 OTP 로그인을 요구하지 않는다.
	 * 성공·403 거절은 actor·target·시각·결과를 감사 로그에 남긴다.
	 * 인증이 없으면 401, 권한·자기 대상은 403, 대상이 없으면 404, ADMIN이 아닌 대상은 409(ADMIN_MFA_RESET_TARGET_INVALID)다.
	 *
	 * @param userId OTP를 초기화할 관리자의 회원 ID
	 */
	@DeleteMapping("/{userId}/mfa")
	@ApiErrorCodes({ ErrorCode.FORBIDDEN, ErrorCode.MEMBER_NOT_FOUND, ErrorCode.ADMIN_MFA_RESET_TARGET_INVALID })
	public ApiResponse<Void> resetMfa(@AuthenticationPrincipal Jwt jwt, @PathVariable Long userId) {
		adminMfaService.reset(CurrentMember.id(jwt), userId);
		return ApiResponse.ok(null);
	}

	/**
	 * 사업자 회원 승인·반려(#283). 승인(APPROVED)하면 그 회원의 주문에 사업자 회원 할인을 적용하고, 반려(REJECTED)에는 사유가
	 * 필요하다(회원의 내 정보에 보인다). 승인한 회원을 반려하면 할인을 멈춘다. 확인할 신청은 목록의 businessStatus=PENDING이다.
	 * 자기 자신이 대상이면 403(FORBIDDEN), 대상이 없으면 404(MEMBER_NOT_FOUND), 신청 내역이 없으면 404(BUSINESS_PROFILE_NOT_FOUND),
	 * 반려 사유가 없으면 400(INVALID_INPUT)
	 *
	 * @param userId 회원 ID
	 */
	@PatchMapping("/{userId}/business")
	@ApiErrorCodes({ ErrorCode.FORBIDDEN, ErrorCode.MEMBER_NOT_FOUND, ErrorCode.BUSINESS_PROFILE_NOT_FOUND,
			ErrorCode.INVALID_INPUT })
	public ApiResponse<AdminMemberDetailResponse> reviewBusiness(@AuthenticationPrincipal Jwt jwt,
			@PathVariable Long userId, @Valid @RequestBody AdminBusinessReviewRequest request) {
		return ApiResponse.ok(adminMemberService.reviewBusiness(CurrentMember.id(jwt), userId, request));
	}

	/**
	 * 회원 정지(SUSPENDED)·해제(ACTIVE). 정지할 때는 사유가 필요하다.
	 *
	 * @param userId 회원 ID
	 */
	@PatchMapping("/{userId}/status")
	public ApiResponse<AdminMemberDetailResponse> changeStatus(@AuthenticationPrincipal Jwt jwt,
			@PathVariable Long userId, @Valid @RequestBody AdminMemberStatusUpdateRequest request) {
		return ApiResponse.ok(adminMemberService.changeStatus(CurrentMember.id(jwt), userId, request));
	}
}
