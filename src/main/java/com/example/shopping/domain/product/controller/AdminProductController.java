package com.example.shopping.domain.product.controller;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.example.shopping.domain.product.dto.response.AdminProductDetailResponse;
import com.example.shopping.domain.product.dto.response.AdminProductSummaryResponse;
import com.example.shopping.domain.product.dto.request.ProductCreateRequest;
import com.example.shopping.domain.product.dto.request.ProductUpdateRequest;
import com.example.shopping.domain.product.dto.request.StockAdjustmentRequest;
import com.example.shopping.domain.product.dto.request.SkuCreateRequest;
import com.example.shopping.domain.product.dto.request.SkuUpdateRequest;
import com.example.shopping.domain.product.entity.ProductStatus;
import com.example.shopping.domain.product.service.AdminProductService;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 관리자 상품·옵션(SKU)·재고 관리. 숨기거나 삭제한 상품도 다룬다. */
@Tag(name = "상품 관리")
@RestController
@RequestMapping("/api/v1/admin/products")
@RequiredArgsConstructor
public class AdminProductController {

	private final AdminProductService adminProductService;

	/**
	 * ADM-003, 004 전체 상품 목록·검색 (?status=&categoryId=&keyword=, 비공개 포함)
	 *
	 * @param status     이 판매 상태의 상품만(ON_SALE, SOLD_OUT, HIDDEN). 없으면 삭제한 상품을 뺀 모두
	 * @param categoryId 이 카테고리의 상품만
	 * @param keyword    상품명에 들어간 글자
	 */
	@GetMapping
	public ApiResponse<PageResponse<AdminProductSummaryResponse>> products(
			@RequestParam(required = false) ProductStatus status,
			@RequestParam(required = false) Long categoryId,
			@RequestParam(required = false) String keyword,
			@PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
		return ApiResponse.ok(adminProductService.search(status, categoryId, keyword, pageable));
	}

	/**
	 * 수정 화면용 상품 상세. 고객용 상세와 달리 비공개 상품과 숨긴 가격·재고 수량까지 내려준다.
	 *
	 * @param productId 상품 ID
	 */
	@GetMapping("/{productId}")
	public ApiResponse<AdminProductDetailResponse> product(@PathVariable Long productId) {
		return ApiResponse.ok(adminProductService.getDetail(productId));
	}

	/**
	 * ADM-006 상품과 옵션(SKU) 등록. 이미지는 파일로 받는다(#285): multipart/form-data로 request(상품 정보 JSON,
	 * 파트 Content-Type: application/json)와 images(이미지 파일, 0~10장)를 보내면 서버가 저장하고 응답의 imageUrl·images[].url로
	 * 주소를 돌려준다. 첫 장이 대표 이미지다. 파일 하나는 JPEG·PNG·GIF·WEBP 5MB 이하이고 아니면 400(INVALID_FILE)·413(FILE_TOO_LARGE),
	 * 10장을 넘으면 400(PRODUCT_IMAGE_LIMIT_EXCEEDED)이다. 이미지 주소(imageUrl·images)를 JSON에 넣으면 400(INVALID_INPUT)이다.
	 * 이미지 없이 등록할 때는 application/json 본문(request와 같은 내용)으로 보내도 된다.
	 */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	@ApiErrorCodes({ ErrorCode.INVALID_FILE, ErrorCode.FILE_TOO_LARGE, ErrorCode.PRODUCT_IMAGE_LIMIT_EXCEEDED,
			ErrorCode.UPLOAD_FAILED, ErrorCode.INVALID_IMAGE_URL })
	public ApiResponse<AdminProductDetailResponse> createProduct(
			@Parameter(description = "상품 정보(JSON). 파트 Content-Type을 application/json으로 보낸다.")
			@Valid @RequestPart("request") ProductCreateRequest request,
			@Parameter(description = "상품 이미지 파일(0~10장, 보낸 순서가 갤러리 순서이고 첫 장이 대표 이미지). JPEG·PNG·GIF·WEBP, 한 장 5MB 이하",
					array = @ArraySchema(schema = @Schema(type = "string", format = "binary")))
			@RequestPart(name = "images", required = false) List<MultipartFile> images) {
		return ApiResponse.ok(adminProductService.create(request, images));
	}

	/** 이미지 없이 상품 등록(application/json). 이미지는 위 multipart 요청으로 보낸다. */
	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	@ApiErrorCodes(ErrorCode.INVALID_IMAGE_URL)
	public ApiResponse<AdminProductDetailResponse> createProductWithoutImages(
			@Valid @RequestBody ProductCreateRequest request) {
		return ApiResponse.ok(adminProductService.create(request, List.of()));
	}

	/**
	 * ADM-004, 005 상품 정보·판매 상태·금액 표시 여부 변경. 옵션과 재고는 옵션 전용 API에서 관리한다.
	 * 이미지를 바꿀 때는 multipart/form-data로 request(바꿀 항목 JSON, 파트 Content-Type: application/json)와 images(이미지 파일,
	 * 1~10장)를 보낸다(#285). 보낸 파일로 갤러리를 통째로 바꾸고 첫 장이 대표 이미지가 된다. images를 보내지 않으면 이미지는 그대로다.
	 * 이미지를 바꾸지 않을 때는 application/json 본문으로 보내도 된다. 이미지 주소(imageUrl·images)를 JSON에 넣으면 400(INVALID_INPUT)이다.
	 *
	 * @param productId 상품 ID
	 */
	@PatchMapping(path = "/{productId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ApiErrorCodes({ ErrorCode.INVALID_FILE, ErrorCode.FILE_TOO_LARGE, ErrorCode.PRODUCT_IMAGE_LIMIT_EXCEEDED,
			ErrorCode.UPLOAD_FAILED })
	public ApiResponse<AdminProductDetailResponse> updateProduct(@PathVariable Long productId,
			@Parameter(description = "바꿀 상품 정보(JSON). 보낸 항목만 바꾼다. 파트 Content-Type을 application/json으로 보낸다.")
			@Valid @RequestPart("request") ProductUpdateRequest request,
			@Parameter(description = "새 상품 이미지 파일(1~10장). 보내면 갤러리를 통째로 바꾸고 첫 장이 대표 이미지가 된다. 보내지 않으면 이미지는 그대로",
					array = @ArraySchema(schema = @Schema(type = "string", format = "binary")))
			@RequestPart(name = "images", required = false) List<MultipartFile> images) {
		return ApiResponse.ok(adminProductService.update(productId, request, images));
	}

	/**
	 * 이미지는 그대로 두고 상품 정보만 변경(application/json). 이미지는 위 multipart 요청으로 바꾼다.
	 *
	 * @param productId 상품 ID
	 */
	@PatchMapping(path = "/{productId}", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ApiResponse<AdminProductDetailResponse> updateProductWithoutImages(@PathVariable Long productId,
			@Valid @RequestBody ProductUpdateRequest request) {
		return ApiResponse.ok(adminProductService.update(productId, request, List.of()));
	}

	/**
	 * 상품 옵션 추가
	 *
	 * @param productId 상품 ID
	 */
	@PostMapping("/{productId}/skus")
	@ResponseStatus(HttpStatus.CREATED)
	@ApiErrorCodes(ErrorCode.INVALID_IMAGE_URL)
	public ApiResponse<AdminProductDetailResponse> addSku(@PathVariable Long productId,
			@Valid @RequestBody SkuCreateRequest request) {
		return ApiResponse.ok(adminProductService.addSku(productId, request));
	}

	/**
	 * 상품 옵션명·가격·사진 수정. 사진(imageUrl)은 보내지 않으면 그대로 두고 null을 보내면 지운다. 재고는 이 API로 바꾸지 않는다.
	 *
	 * @param productId 상품 ID
	 * @param skuId     옵션(SKU) ID
	 */
	@PatchMapping("/{productId}/skus/{skuId}")
	@ApiErrorCodes(ErrorCode.INVALID_IMAGE_URL)
	public ApiResponse<AdminProductDetailResponse> updateSku(@PathVariable Long productId, @PathVariable Long skuId,
			@Valid @RequestBody SkuUpdateRequest request) {
		return ApiResponse.ok(adminProductService.updateSku(productId, skuId, request));
	}

	/**
	 * 주문 이력을 보존하기 위해 SKU 행을 지우지 않고 판매 중지한다.
	 *
	 * @param productId 상품 ID
	 * @param skuId     옵션(SKU) ID
	 */
	@DeleteMapping("/{productId}/skus/{skuId}")
	public ApiResponse<AdminProductDetailResponse> deactivateSku(@PathVariable Long productId,
			@PathVariable Long skuId) {
		return ApiResponse.ok(adminProductService.deactivateSku(productId, skuId));
	}

	/**
	 * ADM-003, 004 상품 삭제. 행을 지우지 않고 상태만 DELETED로 바꾼다.
	 *
	 * @param productId 상품 ID
	 */
	@DeleteMapping("/{productId}")
	public ApiResponse<Void> deleteProduct(@PathVariable Long productId) {
		adminProductService.delete(productId);
		return ApiResponse.ok(null);
	}

	/**
	 * 옵션(SKU) 재고 조정. 관리자가 재고 수량(skus[].stock)을 바꾸는 유일한 API다(옵션 추가 때 처음 재고는 skus[].stock으로 정한다).
	 * 입고는 양수, 파손·분실·실사 차이는 음수로 현재 재고에 더한다. delta는 -1,000,000~1,000,000이고 0이면 400(INVALID_INPUT)이다.
	 * 결과 재고는 0~1,000,000,000이어야 한다. 상품의 판매 상태는 바꾸지 않으며, 판매 중인 옵션의 재고가 모두 0이면 고객 화면에서 품절로 보인다.
	 * 0 아래로 내려가면 409(OUT_OF_STOCK), 상한(10억 개)을 넘으면 400(STOCK_LIMIT_EXCEEDED)
	 *
	 * @param productId 상품 ID
	 * @param skuId     옵션(SKU) ID
	 */
	@PostMapping("/{productId}/skus/{skuId}/stock-adjustments")
	public ApiResponse<AdminProductDetailResponse> adjustStock(@PathVariable Long productId,
			@PathVariable Long skuId, @Valid @RequestBody StockAdjustmentRequest request) {
		return ApiResponse.ok(adminProductService.adjustStock(productId, skuId, request.delta()));
	}
}
