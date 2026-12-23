package com.example.shopping.domain.support.controller;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.support.dto.response.FaqResponse;
import com.example.shopping.domain.support.dto.request.GuestInquiryAccessRequest;
import com.example.shopping.domain.support.dto.request.InquiryCreateRequest;
import com.example.shopping.domain.support.dto.response.InquiryResponse;
import com.example.shopping.domain.support.dto.response.NoticeResponse;
import com.example.shopping.domain.support.service.GuestInquiryService;
import com.example.shopping.domain.support.service.SupportService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 공지사항·FAQ 조회(누구나), 1:1 문의 접수(비회원 가능)와 내 문의 내역 */
@Tag(name = "고객센터")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SupportController {

	private final SupportService supportService;
	private final GuestInquiryService guestInquiryService;

	/** WEB-022 공지 목록. 예약 게시 시각 전의 공지는 나오지 않는다(#231). */
	@GetMapping("/notices")
	public ApiResponse<PageResponse<NoticeResponse>> notices(@PageableDefault(size = 20) Pageable pageable) {
		return ApiResponse.ok(supportService.getNotices(pageable));
	}

	/**
	 * WEB-022 공지 상세. 예약 게시 시각 전이면 404(NOTICE_NOT_FOUND)
	 *
	 * @param noticeId 공지 ID
	 */
	@GetMapping("/notices/{noticeId}")
	public ApiResponse<NoticeResponse> notice(@PathVariable Long noticeId) {
		return ApiResponse.ok(supportService.getNotice(noticeId));
	}

	/** WEB-023 FAQ 조회 */
	@GetMapping("/faqs")
	public ApiResponse<List<FaqResponse>> faqs() {
		return ApiResponse.ok(supportService.getFaqs());
	}

	/**
	 * WEB-024 1:1 문의 접수. 비회원도 가능하며, 로그인 상태면 내 문의 내역에 남는다(docs/inquiry-api.md).
	 * 비회원은 contactPhone·contactEmail 중 하나와 privacyAgreed=true가 필요하다(연락처가 없으면 400 INVALID_INPUT,
	 * 동의가 없으면 400 PRIVACY_CONSENT_REQUIRED). 회원은 연락처 없이 보낼 수 있다.
	 * 같은 Idempotency-Key·같은 내용을 7일 안에 다시 보내면 새로 접수하지 않고 처음 접수 건을 201로 돌려주고
	 * Idempotency-Replayed: true를 붙인다. 같은 키에 다른 내용이면 409(IDEMPOTENCY_KEY_CONFLICT)다.
	 * 키가 없어도 같은 사람이 같은 유형·제목·내용·연락처를 1분 안에 다시 보내면 처음 접수 건을 돌려준다.
	 * 비회원이 guestPassword를 함께 보내면 응답의 id(문의번호)와 그 비밀번호로 나중에 조회·취소할 수 있다(#303).
	 * IP별 요청 제한을 받는다(기본 1분 10번, RATE_LIMIT_PER_MINUTE. 넘으면 429 TOO_MANY_REQUESTS와 Retry-After).
	 * 비회원은 같은 전화번호나 이메일로 24시간에 5건까지 접수한다(넘으면 429 INQUIRY_DAILY_LIMIT_EXCEEDED). 다시 보낸 접수는 세지 않는다.
	 */
	@PostMapping("/support/inquiries")
	@ApiErrorCodes({ ErrorCode.PRIVACY_CONSENT_REQUIRED, ErrorCode.IDEMPOTENCY_KEY_INVALID,
			ErrorCode.IDEMPOTENCY_KEY_CONFLICT, ErrorCode.INQUIRY_DAILY_LIMIT_EXCEEDED })
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201",
			description = "접수했거나, 같은 접수를 다시 보내 처음 접수 건을 돌려줬다.",
			headers = @io.swagger.v3.oas.annotations.headers.Header(name = "Idempotency-Replayed",
				description = "새로 접수했으면 false, 처음 접수 건을 다시 돌려줬으면 true",
				schema = @Schema(type = "string", allowableValues = { "true", "false" })))
	public ResponseEntity<ApiResponse<InquiryResponse>> createInquiry(@AuthenticationPrincipal Jwt jwt,
			@Parameter(description = "재전송 키(선택). 1~128자 ASCII 영문·숫자·._:-(UUID 권장). 접수 화면을 열 때 하나 만들고 "
					+ "응답을 못 받아 다시 보낼 때 같은 값을 쓴다. 7일 동안 기억한다.")
			@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
			@Valid @RequestBody InquiryCreateRequest request) {
		SupportService.InquiryCreation created = supportService.createInquiry(CurrentMember.idOrNull(jwt), request,
				idempotencyKey);
		return ResponseEntity.status(HttpStatus.CREATED)
				.header("Idempotency-Replayed", Boolean.toString(created.replayed()))
				.body(ApiResponse.ok(created.response()));
	}

	/**
	 * WEB-024 내 1:1 문의 내역과 답변(로그인 필요, 토큰 없으면 401). 로그인한 회원이 접수한 문의만 최신순으로 준다.
	 * 비회원으로 접수한 건은 비회원 문의 조회로 본다. page(0부터)·size(기본 20)·sort(id 또는 createdAt, 기본 id,desc)를 받고,
	 * 그 밖의 정렬 기준은 400(INVALID_INPUT)이다. 응답은 content·page·size·totalElements·totalPages다.
	 */
	@GetMapping("/support/inquiries")
	public ApiResponse<PageResponse<InquiryResponse>> myInquiries(@AuthenticationPrincipal Jwt jwt,
			@PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
		return ApiResponse.ok(supportService.getMyInquiries(CurrentMember.id(jwt), pageable));
	}

	/**
	 * 내 1:1 문의 하나와 답변(#234, 로그인 필요). 남의 문의·비회원으로 접수한 문의·취소한 문의·없는 문의는 모두 404(INQUIRY_NOT_FOUND)로
	 * 같게 응답해 다른 사람의 문의가 있는지 알 수 없다.
	 *
	 * @param inquiryId 1:1 문의 ID
	 */
	@GetMapping("/support/inquiries/{inquiryId}")
	@ApiErrorCodes(ErrorCode.INQUIRY_NOT_FOUND)
	public ApiResponse<InquiryResponse> myInquiry(@AuthenticationPrincipal Jwt jwt, @PathVariable Long inquiryId) {
		return ApiResponse.ok(supportService.getMyInquiry(CurrentMember.id(jwt), inquiryId));
	}

	/**
	 * 내 1:1 문의 취소(#299, 로그인 필요). 답변 전(RECEIVED) 문의를 지우며 되돌릴 수 없다. 답변이 달린 문의는 409(INQUIRY_ANSWERED),
	 * 남의 문의·비회원으로 접수한 문의·이미 취소한 문의·없는 문의는 404(INQUIRY_NOT_FOUND)다.
	 *
	 * @param inquiryId 1:1 문의 ID
	 */
	@DeleteMapping("/support/inquiries/{inquiryId}")
	@ApiErrorCodes({ ErrorCode.INQUIRY_NOT_FOUND, ErrorCode.INQUIRY_ANSWERED })
	public ApiResponse<Void> cancelMyInquiry(@AuthenticationPrincipal Jwt jwt, @PathVariable Long inquiryId) {
		supportService.cancelMyInquiry(CurrentMember.id(jwt), inquiryId);
		return ApiResponse.ok(null);
	}

	/**
	 * 비회원 문의 조회(#303). 문의번호와 접수 때 정한 비밀번호로 문의 하나와 답변을 본다. 비밀번호가 주소에 남지 않도록 POST로 받는다.
	 * 틀린 비밀번호, 없는·취소한 문의, 비밀번호 없이 접수한 문의, 회원 문의는 모두 404(INQUIRY_NOT_FOUND)로 같게 응답한다.
	 * 한 문의번호에 1시간 동안 10번 틀리면(취소와 함께 셈) 그 시간이 끝날 때까지 429(INQUIRY_PASSWORD_LOCKED)다.
	 */
	@PostMapping("/support/guest-inquiries/lookup")
	@ApiErrorCodes({ ErrorCode.INQUIRY_NOT_FOUND, ErrorCode.INQUIRY_PASSWORD_LOCKED })
	public ApiResponse<InquiryResponse> guestInquiry(@Valid @RequestBody GuestInquiryAccessRequest request) {
		return ApiResponse.ok(guestInquiryService.lookup(request.inquiryId(), request.password()));
	}

	/**
	 * 비회원 문의 취소(#303). 문의번호와 접수 때 정한 비밀번호로 답변 전(RECEIVED) 문의를 지우며 되돌릴 수 없다.
	 * 답변이 달린 문의는 409(INQUIRY_ANSWERED)다. 404와 429는 비회원 문의 조회와 같다.
	 */
	@PostMapping("/support/guest-inquiries/cancel")
	@ApiErrorCodes({ ErrorCode.INQUIRY_NOT_FOUND, ErrorCode.INQUIRY_ANSWERED, ErrorCode.INQUIRY_PASSWORD_LOCKED })
	public ApiResponse<Void> cancelGuestInquiry(@Valid @RequestBody GuestInquiryAccessRequest request) {
		guestInquiryService.cancel(request.inquiryId(), request.password());
		return ApiResponse.ok(null);
	}
}
