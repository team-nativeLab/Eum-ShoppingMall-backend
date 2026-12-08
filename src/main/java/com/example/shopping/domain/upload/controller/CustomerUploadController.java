package com.example.shopping.domain.upload.controller;

import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.example.shopping.domain.upload.dto.response.CustomerUploadResponse;
import com.example.shopping.domain.upload.service.CustomerUploadService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/**
 * 고객 이미지 업로드(1-3). 로그인한 회원이 사진 리뷰·취소·반품·교환 신청에 붙일 이미지를 올린다.
 * 관리자 업로드(/api/v1/uploads, presigned)는 그대로 관리자 전용이다.
 */
@Tag(name = "이미지 업로드")
@RestController
@RequestMapping("/api/v1/me/uploads")
@RequiredArgsConstructor
public class CustomerUploadController {

	private final CustomerUploadService customerUploadService;

	/**
	 * 이미지 하나를 올리고 fileKey와 주소를 받는다. 로그인이 필요하다(없으면 401).
	 * multipart/form-data의 file 필드에 JPEG·PNG·GIF·WEBP 이미지 하나를 담는다. 서버가 실제 이미지 형식을 판별하고 디코딩하므로
	 * 파일명·Content-Type을 바꿔도 다른 형식은 400(INVALID_FILE)이고, 5MB(5,242,880바이트)를 넘으면 413(FILE_TOO_LARGE)이다.
	 * 받은 fileKey는 리뷰 작성의 imageKeys나 신청의 attachments[].fileKey로 보낸다. IP당 분당 요청 수를 제한한다(429).
	 *
	 * @param file 올릴 이미지 하나(JPEG·PNG·GIF·WEBP, 최대 5MB)
	 */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ApiErrorCodes({ ErrorCode.INVALID_FILE, ErrorCode.FILE_TOO_LARGE, ErrorCode.UPLOAD_FAILED })
	public ApiResponse<CustomerUploadResponse> upload(@AuthenticationPrincipal Jwt jwt,
			@Parameter(description = "JPEG·PNG·GIF·WEBP 이미지 파일, 최대 5MB. 서버가 실제 이미지 형식과 디코딩을 검사합니다.",
					schema = @Schema(type = "string", format = "binary"))
			@RequestPart("file") MultipartFile file) {
		return ApiResponse.ok(customerUploadService.upload(CurrentMember.id(jwt), file));
	}
}
