package com.example.shopping.domain.benefit.controller;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.benefit.dto.request.AdminPointRequest;
import com.example.shopping.domain.benefit.dto.response.AdminPointIdempotencyResponse;
import com.example.shopping.domain.benefit.dto.response.AdminPointResponse;
import com.example.shopping.domain.benefit.service.PointService;
import com.example.shopping.domain.benefit.service.AdminPointIdempotencyService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 적립금 관리(#256). 회원의 지금 잔액은 회원 상세(GET /api/v1/admin/users/{userId})의 pointBalance로 본다. */
@Tag(name = "적립금 관리")
@RestController
@RequestMapping("/api/v1/admin/points")
@RequiredArgsConstructor
public class AdminPointController {

	private final PointService pointService;
	private final AdminPointIdempotencyService idempotencyService;

	/**
	 * 적립금 내역. 최근 것부터
	 *
	 * @param memberId 이 회원의 내역만. 없으면 모든 회원
	 */
	@GetMapping
	public ApiResponse<PageResponse<AdminPointResponse>> history(@RequestParam(required = false) Long memberId,
			@PageableDefault(size = 20) Pageable pageable) {
		return ApiResponse.ok(pointService.adminHistory(memberId, pageable));
	}

	/**
	 * 적립금 지급(양수)·차감(음수). Idempotency-Key는 필수이며 1~128자의 영문·숫자·점·밑줄·콜론·하이픈을 받는다.
	 * 같은 관리자와 이 API에서 같은 키·같은 본문을 7일 안에 다시 보내면 최초 결과를 재생하고
	 * Idempotency-Replayed: true를 돌려준다. 같은 키에 다른 본문이면 409(IDEMPOTENCY_KEY_CONFLICT),
	 * 최초 성공에는 Idempotency-Replayed: false를 돌려준다. 보존 기간은 7일이다. 기간이 지나면 같은 키가 새 요청으로 처리될 수 있으므로,
	 * 키를 재사용하거나 7일 뒤 재시도하지 않는다.
	 * 키 범위는 관리자 ID와 이 작업이며 다른 관리자·작업과 공유하지 않는다.
	 * 클라이언트가 응답 시간 초과로 결과를 모르면 같은 키·본문으로 재시도한다. 새 작업은 항상 새 키를 만든다.
	 * 잔액보다 많이 빼면 409(POINTS_INSUFFICIENT), 0원이면 400(POINTS_ZERO_AMOUNT),
	 * 없거나 탈퇴한 회원이면 404(MEMBER_NOT_FOUND)
	 */
	@PostMapping
	@ApiErrorCodes({ ErrorCode.IDEMPOTENCY_KEY_REQUIRED, ErrorCode.IDEMPOTENCY_KEY_INVALID,
			ErrorCode.IDEMPOTENCY_KEY_CONFLICT, ErrorCode.POINTS_INSUFFICIENT, ErrorCode.POINTS_ZERO_AMOUNT,
			ErrorCode.MEMBER_NOT_FOUND })
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "적립금이 반영되었습니다. 재전송 응답은 원래 원장 결과이며 헤더로 표시합니다.",
			headers = @io.swagger.v3.oas.annotations.headers.Header(name = "Idempotency-Replayed",
				description = "최초 성공이면 false, 저장한 성공 결과 재생이면 true",
				schema = @Schema(type = "string", allowableValues = { "true", "false" })))
	public ResponseEntity<ApiResponse<AdminPointResponse>> adjust(@AuthenticationPrincipal Jwt jwt,
			@Parameter(description = "이 관리자·이 작업 범위에서 고유한 재시도 키. 1~128자 ASCII 영문·숫자·._:-", required = true)
			@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
			@Valid @RequestBody AdminPointRequest request) {
		AdminPointIdempotencyService.Result result = idempotencyService.adjust(CurrentMember.id(jwt),
				idempotencyKey, request);
		return ResponseEntity.status(HttpStatus.CREATED)
				.header("Idempotency-Replayed", Boolean.toString(result.replayed()))
				.body(ApiResponse.ok(result.response()));
	}

	/**
	 * Idempotency-Key로 처리 결과 조회(3-5). POST /api/v1/admin/points에 보낸 키로 처음 성공한 지급·차감 결과를 돌려준다.
	 * 응답 시간 초과 등으로 결과를 모를 때, 다시 보내기 전에 이 API로 처리 여부를 확인할 수 있다. 조회는 아무것도 바꾸지 않는다.
	 * 키 범위는 POST와 같다(이 API를 부른 관리자). 다른 관리자가 같은 키로 처리한 결과는 보이지 않는다.
	 * 처리한 적이 없거나 보존 기간(7일)이 지났으면 404(IDEMPOTENCY_KEY_NOT_FOUND), 키 형식이 틀리면 400(IDEMPOTENCY_KEY_INVALID)
	 *
	 * @param idempotencyKey POST /api/v1/admin/points에 보낸 Idempotency-Key 헤더 값(1~128자 ASCII 영문·숫자·._:-)
	 */
	@GetMapping("/idempotency-keys/{idempotencyKey}")
	@ApiErrorCodes({ ErrorCode.IDEMPOTENCY_KEY_INVALID, ErrorCode.IDEMPOTENCY_KEY_NOT_FOUND })
	public ApiResponse<AdminPointIdempotencyResponse> idempotencyResult(@AuthenticationPrincipal Jwt jwt,
			@PathVariable String idempotencyKey) {
		return ApiResponse.ok(AdminPointIdempotencyResponse.from(
				idempotencyService.find(CurrentMember.id(jwt), idempotencyKey)));
	}
}
