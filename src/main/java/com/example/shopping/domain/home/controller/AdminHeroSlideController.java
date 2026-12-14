package com.example.shopping.domain.home.controller;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.example.shopping.domain.home.dto.HomeLayout.HeroSlide;
import com.example.shopping.domain.home.dto.request.HeroSlideRequest;
import com.example.shopping.domain.home.service.AdminHeroSlideService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 홈 맨 위 히어로 슬라이드 관리. 대표 문구·상세 문구·버튼 이동 경로·이미지(파일)를 한 장씩 등록·수정·삭제한다.
 * 고객 홈(GET /api/v1/home)의 heroSlides로 나간다. 최대 5장이고 순서는 등록한 순서다.
 */
@Tag(name = "홈 편성 관리")
@RestController
@RequestMapping("/api/v1/admin/home/hero-slides")
@RequiredArgsConstructor
public class AdminHeroSlideController {

	private final AdminHeroSlideService adminHeroSlideService;

	/** 히어로 슬라이드(보여 줄 순서대로) */
	@GetMapping
	public ApiResponse<List<HeroSlide>> heroSlides() {
		return ApiResponse.ok(adminHeroSlideService.getAll());
	}

	/**
	 * 히어로 슬라이드를 맨 뒤에 등록한다. multipart/form-data로 request(문구·버튼 JSON, 파트 Content-Type: application/json)와
	 * image(JPEG·PNG·GIF·WEBP 이미지 하나, 필수)를 보낸다. 서버가 이미지를 저장하고 응답의 imageUrl로 주소를 돌려준다.
	 * 5장을 넘으면 400(HERO_SLIDE_LIMIT_EXCEEDED), 다른 형식은 400(INVALID_FILE), 5MB를 넘으면 413(FILE_TOO_LARGE)이다.
	 */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	@ApiErrorCodes({ ErrorCode.HERO_SLIDE_LIMIT_EXCEEDED, ErrorCode.INVALID_FILE, ErrorCode.FILE_TOO_LARGE,
			ErrorCode.UPLOAD_FAILED })
	public ApiResponse<HeroSlide> createHeroSlide(
			@Parameter(description = "문구·버튼(JSON). 파트 Content-Type을 application/json으로 보낸다.")
			@Valid @RequestPart("request") HeroSlideRequest request,
			@Parameter(description = "슬라이드 이미지(JPEG·PNG·GIF·WEBP, 최대 5MB)",
					schema = @Schema(type = "string", format = "binary"))
			@RequestPart("image") MultipartFile image) {
		return ApiResponse.ok(adminHeroSlideService.create(request, image));
	}

	/**
	 * 히어로 슬라이드를 바꾼다. 등록과 같은 multipart 형식이고 image를 보내지 않으면 이미지는 그대로다.
	 * 문구·버튼만 바꿀 때는 application/json 본문(request와 같은 내용)으로 보내도 된다. 없는 ID면 404(HERO_SLIDE_NOT_FOUND)다.
	 *
	 * @param slideId 슬라이드 ID
	 */
	@PutMapping(path = "/{slideId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ApiErrorCodes({ ErrorCode.HERO_SLIDE_NOT_FOUND, ErrorCode.INVALID_FILE, ErrorCode.FILE_TOO_LARGE,
			ErrorCode.UPLOAD_FAILED })
	public ApiResponse<HeroSlide> updateHeroSlide(@PathVariable String slideId,
			@Parameter(description = "문구·버튼(JSON). 파트 Content-Type을 application/json으로 보낸다.")
			@Valid @RequestPart("request") HeroSlideRequest request,
			@Parameter(description = "새 슬라이드 이미지(JPEG·PNG·GIF·WEBP, 최대 5MB). 보내지 않으면 이미지는 그대로",
					schema = @Schema(type = "string", format = "binary"))
			@RequestPart(name = "image", required = false) MultipartFile image) {
		return ApiResponse.ok(adminHeroSlideService.update(slideId, request, image));
	}

	/**
	 * 이미지는 그대로 두고 문구·버튼만 바꾼다(application/json).
	 *
	 * @param slideId 슬라이드 ID
	 */
	@PutMapping(path = "/{slideId}", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ApiResponse<HeroSlide> updateHeroSlideText(@PathVariable String slideId,
			@Valid @RequestBody HeroSlideRequest request) {
		return ApiResponse.ok(adminHeroSlideService.update(slideId, request, null));
	}

	/**
	 * 히어로 슬라이드를 지운다. 없는 ID면 404(HERO_SLIDE_NOT_FOUND)다.
	 *
	 * @param slideId 슬라이드 ID
	 */
	@DeleteMapping("/{slideId}")
	@ApiErrorCodes(ErrorCode.HERO_SLIDE_NOT_FOUND)
	public ApiResponse<Void> deleteHeroSlide(@PathVariable String slideId) {
		adminHeroSlideService.delete(slideId);
		return ApiResponse.ok(null);
	}
}
