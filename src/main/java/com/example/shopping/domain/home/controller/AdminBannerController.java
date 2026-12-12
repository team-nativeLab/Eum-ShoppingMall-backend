package com.example.shopping.domain.home.controller;

import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.example.shopping.domain.home.dto.response.BannerResponse;
import com.example.shopping.domain.home.service.AdminBannerService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 홈 배너 관리(#285). 1~3번 칸으로 고정이고 칸별 이미지만 파일로 바꾼다. */
@Tag(name = "배너 관리")
@RestController
@RequestMapping("/api/v1/admin/banners")
@RequiredArgsConstructor
public class AdminBannerController {

	private final AdminBannerService adminBannerService;

	/** 배너 1~3번 칸. 늘 세 개이고, 이미지를 아직 올리지 않은 칸은 imageUrl이 null이다. */
	@GetMapping
	public ApiResponse<List<BannerResponse>> banners() {
		return ApiResponse.ok(adminBannerService.getAll());
	}

	/**
	 * 그 칸의 배너 이미지를 바꾼다. multipart/form-data의 file 필드에 JPEG·PNG·GIF·WEBP 이미지 하나를 담는다.
	 * 서버가 실제 이미지 형식을 판별해 저장하고 응답의 imageUrl로 주소를 돌려준다. 이미지 주소를 직접 받지 않는다.
	 * 다른 형식은 400(INVALID_FILE), 5MB(5,242,880바이트)를 넘으면 413(FILE_TOO_LARGE), 칸 번호가 1~3이 아니면 404(BANNER_NOT_FOUND)다.
	 * 배너 등록·삭제와 순서·노출·연결 주소 변경은 없다.
	 *
	 * @param slot 칸 번호(1~3)
	 * @param file 배너 이미지 하나(JPEG·PNG·GIF·WEBP, 최대 5MB)
	 */
	@PutMapping(path = "/{slot}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ApiErrorCodes({ ErrorCode.BANNER_NOT_FOUND, ErrorCode.INVALID_FILE, ErrorCode.FILE_TOO_LARGE,
			ErrorCode.UPLOAD_FAILED })
	public ApiResponse<BannerResponse> changeImage(@PathVariable int slot,
			@Parameter(description = "JPEG·PNG·GIF·WEBP 이미지 파일, 최대 5MB. 서버가 실제 이미지 형식과 디코딩을 검사합니다.",
					schema = @Schema(type = "string", format = "binary"))
			@RequestPart("file") MultipartFile file) {
		return ApiResponse.ok(adminBannerService.changeImage(slot, file));
	}
}
