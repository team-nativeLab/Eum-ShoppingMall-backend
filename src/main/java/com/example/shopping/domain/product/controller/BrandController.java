package com.example.shopping.domain.product.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.product.dto.response.BrandResponse;
import com.example.shopping.domain.product.service.BrandService;
import com.example.shopping.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** 브랜드 목록·상세(누구나). 브랜드의 상품은 GET /api/v1/products?brand={name}으로 본다. */
@Tag(name = "브랜드")
@RestController
@RequestMapping("/api/v1/brands")
@RequiredArgsConstructor
public class BrandController {

	/** 대표 브랜드가 있을 때의 응답 예시. data는 브랜드 상세(Detail)의 배열이다(OpenApiDocsTests가 확인). */
	private static final String FEATURED_EXAMPLE = """
			{
			  "success": true,
			  "code": "SUCCESS",
			  "message": "OK",
			  "data": [{
			    "id": 1,
			    "name": "하이세이프",
			    "englishName": "HighSafe",
			    "logoUrl": "https://cdn.example.com/products/2026/11/0b6f2c1e-8a4d-4c2e-9f1a-2b7d5e6c9a10.webp",
			    "tagline": "추락 방지 전문 브랜드",
			    "productCount": 12,
			    "coverImageUrl": "https://cdn.example.com/products/2026/11/7c1d9e2f-3b4a-4d5e-8f6a-1b2c3d4e5f60.webp",
			    "mainField": "추락 방지",
			    "originCountry": "대한민국",
			    "certification": "KCs 안전인증",
			    "story": {"title": "현장을 지키는 30년", "body": "1995년부터 추락 방지 장비를 만들어 왔습니다."},
			    "logoSettings": {"fit": "contain", "width": 240, "height": 96},
			    "accentColor": "#2F6F62",
			    "coverSettings": {"fit": "cover", "width": 1200, "height": 704}
			  }],
			  "timestamp": "2026-11-14T12:00:00+09:00"
			}
			""";

	/** 대표 브랜드가 없을 때의 응답 예시. data는 null이 아니라 빈 배열이다. */
	private static final String NO_FEATURED_EXAMPLE = """
			{"success": true, "code": "SUCCESS", "message": "OK", "data": [], "timestamp": "2026-11-14T12:00:00+09:00"}
			""";

	private final BrandService brandService;

	/** 보이는 브랜드 목록. 정렬 순서·이름 순 */
	@GetMapping
	public ApiResponse<List<BrandResponse.Summary>> brands() {
		return ApiResponse.ok(brandService.list());
	}

	/**
	 * 대표 브랜드 목록. 보이는 대표 브랜드를 정렬 순서·ID 순으로 모두 준다. 화면에 하나만 보여 줄 때는 첫 항목을 쓴다.
	 * 대표 브랜드가 없으면 data가 빈 배열이다(null이 아니다).
	 */
	@GetMapping("/featured")
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", useReturnTypeSchema = true,
			description = "대표 브랜드 상세 배열. 대표 브랜드가 없으면 data가 빈 배열이다.",
			content = @Content(mediaType = "application/json", examples = {
					@ExampleObject(name = "대표 브랜드 있음", value = FEATURED_EXAMPLE),
					@ExampleObject(name = "대표 브랜드 없음", value = NO_FEATURED_EXAMPLE) }))
	public ApiResponse<List<BrandResponse.Detail>> featured() {
		return ApiResponse.ok(brandService.featured());
	}

	/**
	 * 브랜드 상세. 숨긴 브랜드는 404(BRAND_NOT_FOUND)
	 *
	 * @param brandId 브랜드 ID
	 */
	@GetMapping("/{brandId}")
	public ApiResponse<BrandResponse.Detail> brand(@PathVariable Long brandId) {
		return ApiResponse.ok(brandService.get(brandId));
	}
}
