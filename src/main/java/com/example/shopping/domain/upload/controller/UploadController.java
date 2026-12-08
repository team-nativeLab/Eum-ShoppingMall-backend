package com.example.shopping.domain.upload.controller;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.example.shopping.domain.upload.dto.request.PresignedUploadCompleteRequest;
import com.example.shopping.domain.upload.dto.request.PresignedUrlRequest;
import com.example.shopping.domain.upload.dto.response.PresignedUrlResponse;
import com.example.shopping.domain.upload.dto.response.UploadResponse;
import com.example.shopping.domain.upload.service.UploadService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 경로가 /admin 밖이지만 모두 관리자 전용이다 (SecurityConfig의 /api/v1/uploads/**). */
@Tag(name = "이미지 업로드")
@RestController
@RequestMapping("/api/v1/uploads")
@RequiredArgsConstructor
public class UploadController {

	private final UploadService uploadService;

	/**
	 * ADM-006, 007 상품·배너 이미지 업로드 후 URL 반환.
	 * multipart/form-data의 file 필드에 JPEG·PNG·GIF·WEBP 이미지 하나를 담아 보낸다. 실제 이미지 형식을 판별해 디코딩하고,
	 * 5 MiB(5,242,880바이트)를 초과하면 저장 전에 413(FILE_TOO_LARGE)로 거절한다. 파일명과 브라우저 MIME은 저장에 쓰지 않는다.
	 * 서버가 UUID 파일명과 확장자를 정해 저장하고 공개 URL을 반환한다. 이미지 응답은 URL을 아는 누구나 읽을 수 있으므로 개인정보 이미지를 올리지 않는다.
	 * 이 경로와 presigned upload 경로는 모두 관리자 Bearer 인증이 필요하다. 구매자 첨부는 회원 인증이 필요한 POST /api/v1/me/uploads를 사용한다.
	 *
	 * @param file 올릴 이미지 하나(JPEG·PNG·GIF·WEBP, 최대 5 MiB). 요청 filename·Content-Type과 무관하게 서버가 실제 이미지 형식을 검증하고 디코딩한다.
	 */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ApiErrorCodes({ ErrorCode.INVALID_FILE, ErrorCode.FILE_TOO_LARGE, ErrorCode.UPLOAD_FAILED })
	public ApiResponse<UploadResponse> upload(
			@Parameter(description = "JPEG·PNG·GIF·WEBP 이미지 파일, 최대 5 MiB. 서버가 실제 이미지 형식과 디코딩을 검사합니다.",
					schema = @Schema(type = "string", format = "binary"))
			@RequestPart("file") MultipartFile file) {
		// @RequestParam으로 받으면 springdoc이 요청 본문(multipart)을 문서에 그리지 않는다(#265). 받는 값과 오류는 같다.
		return ApiResponse.ok(uploadService.uploadImage(file));
	}

	/** S3에 직접 올릴 주소를 받는다 (upload.storage=s3일 때만). 올린 뒤에는 /complete를 호출해야 한다. */
	@PostMapping("/presigned-url")
	@ApiErrorCodes({ ErrorCode.PRESIGNED_UPLOAD_NOT_SUPPORTED, ErrorCode.UPLOAD_FAILED })
	public ApiResponse<PresignedUrlResponse> getPresignedUrl(@Valid @RequestBody PresignedUrlRequest request) {
		return ApiResponse.ok(uploadService.getPresignedUrl(request));
	}

	/** 직접 올린 파일을 확인하고 이미지 주소를 받는다. 실제 이미지가 아니거나 5MB를 넘으면 파일을 지우고 400 */
	@PostMapping("/complete")
	@ApiErrorCodes({ ErrorCode.INVALID_FILE, ErrorCode.UPLOAD_NOT_FOUND, ErrorCode.PRESIGNED_UPLOAD_NOT_SUPPORTED,
			ErrorCode.UPLOAD_FAILED })
	public ApiResponse<UploadResponse> completePresignedUpload(
			@Valid @RequestBody PresignedUploadCompleteRequest request) {
		return ApiResponse.ok(uploadService.completePresignedUpload(request));
	}
}
