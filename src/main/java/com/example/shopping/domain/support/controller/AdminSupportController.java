package com.example.shopping.domain.support.controller;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.support.dto.response.AdminInquiryDetailResponse;
import com.example.shopping.domain.support.dto.response.AdminInquirySummaryResponse;
import com.example.shopping.domain.support.dto.response.AdminNoticeResponse;
import com.example.shopping.domain.support.dto.request.FaqCreateRequest;
import com.example.shopping.domain.support.dto.response.AdminFaqResponse;
import com.example.shopping.domain.support.dto.request.FaqUpdateRequest;
import com.example.shopping.domain.support.dto.request.AdminInquiryUpdateRequest;
import com.example.shopping.domain.support.dto.request.NoticeCreateRequest;
import com.example.shopping.domain.support.dto.request.NoticeUpdateRequest;
import com.example.shopping.domain.support.entity.InquiryStatus;
import com.example.shopping.domain.support.entity.NoticeStatus;
import com.example.shopping.domain.support.service.AdminSupportService;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 공지사항·FAQ·1:1 문의 관리. 문의 조회는 감사 로그에 남는다. */
@Tag(name = "고객센터 관리")
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminSupportController {

	private final AdminSupportService adminSupportService;

	/**
	 * 전체 공지 목록 (비공개·예약 포함, 고정 공지 먼저)
	 *
	 * @param status 이 게시 상태의 공지만(#231). PUBLISHED(게시 중), SCHEDULED(예약), HIDDEN(숨김). 없으면 모두
	 */
	@GetMapping("/notices")
	public ApiResponse<PageResponse<AdminNoticeResponse>> notices(@RequestParam(required = false) NoticeStatus status,
			@PageableDefault(size = 20) Pageable pageable) {
		return ApiResponse.ok(adminSupportService.getNotices(status, pageable));
	}

	/** 공지 등록 (상단 고정·공개 여부·예약 게시 시각 지정) */
	@PostMapping("/notices")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<AdminNoticeResponse> createNotice(@Valid @RequestBody NoticeCreateRequest request) {
		return ApiResponse.ok(adminSupportService.createNotice(request));
	}

	/**
	 * 공지 수정. 잠시 내릴 때는 삭제 대신 비공개로 전환한다.
	 *
	 * @param noticeId 공지 ID
	 */
	@PatchMapping("/notices/{noticeId}")
	public ApiResponse<AdminNoticeResponse> updateNotice(@PathVariable Long noticeId,
			@Valid @RequestBody NoticeUpdateRequest request) {
		return ApiResponse.ok(adminSupportService.updateNotice(noticeId, request));
	}

	/**
	 * 공지사항 삭제
	 *
	 * @param noticeId 공지 ID
	 */
	@DeleteMapping("/notices/{noticeId}")
	public ApiResponse<Void> deleteNotice(@PathVariable Long noticeId) {
		adminSupportService.deleteNotice(noticeId);
		return ApiResponse.ok(null);
	}

	/** FAQ 목록(숨긴 FAQ 포함, 정렬 순서대로). 고객용 GET /api/v1/faqs는 노출하는 FAQ만 준다. */
	@GetMapping("/faqs")
	public ApiResponse<List<AdminFaqResponse>> faqs() {
		return ApiResponse.ok(adminSupportService.getFaqs());
	}

	/** FAQ 등록 (분류·질문·답변·표시 순서·노출 여부) */
	@PostMapping("/faqs")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<AdminFaqResponse> createFaq(@Valid @RequestBody FaqCreateRequest request) {
		return ApiResponse.ok(adminSupportService.createFaq(request));
	}

	/**
	 * FAQ 수정. 보낸 항목만 바꾼다.
	 *
	 * @param faqId FAQ ID
	 */
	@PatchMapping("/faqs/{faqId}")
	public ApiResponse<AdminFaqResponse> updateFaq(@PathVariable Long faqId,
			@Valid @RequestBody FaqUpdateRequest request) {
		return ApiResponse.ok(adminSupportService.updateFaq(faqId, request));
	}

	/**
	 * FAQ 삭제
	 *
	 * @param faqId FAQ ID
	 */
	@DeleteMapping("/faqs/{faqId}")
	public ApiResponse<Void> deleteFaq(@PathVariable Long faqId) {
		adminSupportService.deleteFaq(faqId);
		return ApiResponse.ok(null);
	}

	/**
	 * 1:1 문의 목록 (?status=RECEIVED|ANSWERED)
	 *
	 * @param status 이 처리 상태의 문의만. RECEIVED(접수), ANSWERED(답변 완료). 없으면 모두
	 */
	@GetMapping("/inquiries")
	public ApiResponse<PageResponse<AdminInquirySummaryResponse>> inquiries(
			@RequestParam(required = false) InquiryStatus status,
			@PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
		return ApiResponse.ok(adminSupportService.getInquiries(status, pageable));
	}

	/**
	 * 1:1 문의 상세 (내용·연락 정보·기존 답변)
	 *
	 * @param inquiryId 1:1 문의 ID
	 */
	@GetMapping("/inquiries/{inquiryId}")
	public ApiResponse<AdminInquiryDetailResponse> inquiry(@PathVariable Long inquiryId) {
		return ApiResponse.ok(adminSupportService.getInquiry(inquiryId));
	}

	/**
	 * 1:1 문의 답변·내부 메모. 보낸 항목만 바꾼다. 답변을 보내면 ANSWERED, 빈 문자열이면 답변을 지우고 RECEIVED
	 *
	 * @param inquiryId 1:1 문의 ID
	 */
	@PatchMapping("/inquiries/{inquiryId}")
	public ApiResponse<AdminInquiryDetailResponse> updateInquiry(@PathVariable Long inquiryId,
			@Valid @RequestBody AdminInquiryUpdateRequest request) {
		return ApiResponse.ok(adminSupportService.updateInquiry(inquiryId, request));
	}
}
