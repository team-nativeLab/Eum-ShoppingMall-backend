package com.example.shopping.domain.home.controller;

import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.example.shopping.domain.home.dto.request.BannerRequest;
import com.example.shopping.domain.home.dto.response.BannerResponse;
import com.example.shopping.domain.home.service.AdminBannerService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 홈 배너 관리(#285). 1~3번 칸으로 고정이고 칸별 이미지(파일)·대표 문구·상세 문구만 바꾼다. */
@Tag(name = "배너 관리")
@RestController
@RequestMapping("/api/v1/admin/banners")
@RequiredArgsConstructor
public class AdminBannerController {

	private final AdminBannerService adminBannerService;

	/** 배너 1~3번 칸. 늘 세 개이고, 이미지를 아직 올리지 않은 칸은 imageUrl이 null이고 문구는 빈 문자열이다. */
	@GetMapping
	public ApiResponse<List<BannerResponse>> banners() {
		return ApiResponse.ok(adminBannerService.getAll());
	}

	/**
	 * 그 칸의 배너를 바꾼다. multipart/form-data로 request(문구 JSON, 파트 Content-Type: application/json)와
	 * image(JPEG·PNG·GIF·WEBP 이미지 하나)를 보낸다. image를 보내지 않으면 이미지는 그대로이고, 이미지가 없는 칸이면
	 * 400(BANNER_IMAGE_REQUIRED)이다. 서버가 실제 이미지 형식을 판별해 저장하고 응답의 imageUrl로 주소를 돌려준다. 이미지 주소는 받지 않는다.
	 * 다른 형식은 400(INVALID_FILE), 5MB(5,242,880바이트)를 넘으면 413(FILE_TOO_LARGE), 칸 번호가 1~3이 아니면 404(BANNER_NOT_FOUND)다.
	 * 문구만 바꿀 때는 application/json 본문(request와 같은 내용)으로 보내도 된다. 배너 등록·삭제와 이동 주소는 없다.
	 *
	 * @param slot 칸 번호(1~3)
	 */
	@PutMapping(path = "/{slot}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ApiErrorCodes({ ErrorCode.BANNER_NOT_FOUND, ErrorCode.BANNER_IMAGE_REQUIRED, ErrorCode.INVALID_FILE,
			ErrorCode.FILE_TOO_LARGE, ErrorCode.UPLOAD_FAILED })
	public ApiResponse<BannerResponse> updateBanner(@PathVariable int slot,
			@Parameter(description = "배너 문구(JSON). 파트 Content-Type을 application/json으로 보낸다.")
			@Valid @RequestPart("request") BannerRequest request,
			@Parameter(description = "새 배너 이미지(JPEG·PNG·GIF·WEBP, 최대 5MB). 보내지 않으면 이미지는 그대로",
					schema = @Schema(type = "string", format = "binary"))
			@RequestPart(name = "image", required = false) MultipartFile image) {
		return ApiResponse.ok(adminBannerService.update(slot, request, image));
	}

	/**
	 * 이미지는 그대로 두고 문구만 바꾼다(application/json). 이미지가 없는 칸이면 400(BANNER_IMAGE_REQUIRED)이다.
	 *
	 * @param slot 칸 번호(1~3)
	 */
	@PutMapping(path = "/{slot}", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ApiResponse<BannerResponse> updateBannerText(@PathVariable int slot, @Valid @RequestBody BannerRequest request) {
		return ApiResponse.ok(adminBannerService.update(slot, request, null));
	}
}
