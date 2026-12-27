package com.example.shopping.domain.product.dto.request;

import java.util.List;

import com.example.shopping.domain.product.entity.Certification;
import com.example.shopping.domain.product.entity.ProductDescriptionFormat;
import com.example.shopping.domain.product.entity.ProductStatus;
import com.example.shopping.domain.product.entity.ShippingFeeType;
import com.example.shopping.global.validation.ValidationPatterns;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 상품 등록
 *
 * @param categoryId        카테고리 ID. 없으면 생략
 * @param name              상품명(200자 이하)
 * @param description       상품 설명(20,000자 이하). 서식은 descriptionFormat
 * @param basePrice         대표 판매가(원). 옵션이 없는 상품의 가격이다. 판매 중인 옵션이 있으면 고객 화면의 가격·가격대 필터·가격순 정렬·할인 판정은
 *                          가장 낮은 옵션 가격을 쓰고(#305), 주문 단가는 고른 옵션의 가격이다.
 * @param listPrice         정가. 고객 화면의 판매가보다 높으면 할인 전 가격으로 표시된다. 없으면 생략
 * @param priceVisible      생략하면 가격 공개(true)
 * @param brand             브랜드 이름. 브랜드 필터에 쓰인다.
 * @param certifications    받은 안전 인증 (KCS, SELF_CONFIRMATION, TYPE_APPROVAL). 없으면 생략
 * @param recommendScore    추천순 정렬 점수. 클수록 앞에 나온다. 생략하면 0
 * @param status            판매·노출 상태. ON_SALE(보이고 주문 가능), SOLD_OUT(보이지만 품절), HIDDEN(고객에게 숨김).
 *                          생략하면 ON_SALE. DELETED는 400(삭제는 삭제 API)
 * @param skus              옵션 목록. 고객에게 노출하는 상품은 하나 이상 필요하고, 비공개 상품은 생략 가능
 * @param productCode       상품 코드(영문·숫자로 시작, 영문·숫자·-·_ 50자 이내). 다른 상품과 겹치면 409(PRODUCT_CODE_DUPLICATED)
 * @param modelName         모델명(100자 이하)
 * @param summary           목록·상세 위쪽의 한 줄 요약(300자 이하)
 * @param countryOfOrigin   원산지(50자 이하)
 * @param shippingEstimate  배송 예정 안내(100자 이하, 예: 평일 기준 2~3일 이내 출고)
 * @param descriptionFormat 상품 설명 서식. PLAIN(평문), RICH_V1(제한된 서식). 없으면 PLAIN
 *                          (이미지는 이 요청에 넣지 않고 multipart의 images 파일로 보낸다, #285. 나머지 상세 정보는 ProductDetailFields 참고)
 * @param specifications    사양 표(20줄까지)
 * @param featured          베스트 상품 목록(?collection=featured)에 넣을지(#207). 없으면 false
 * @param todayDeal         오늘의 상품 목록(?collection=today)에 넣을지(#207). 없으면 false
 * @param supplierId        발주처 ID(#208). 없는 발주처는 404. 없으면 지정하지 않는다
 * @param shippingFeeType       상품별 배송비 방식(#283). DEFAULT(쇼핑몰 기본 정책), FREE(무료), FIXED(고정 배송비),
 *                              CONDITIONAL_FREE(이 상품 금액이 기준 이상이면 무료). 생략하면 DEFAULT
 * @param shippingFee           상품별 배송비(원). FIXED·CONDITIONAL_FREE에 필요하고 다른 방식이면 무시한다
 * @param freeShippingThreshold 조건부 무료 기준(원). CONDITIONAL_FREE에 필요하고 다른 방식이면 무시한다.
 *                              필요한 값이 없으면 400(PRODUCT_SHIPPING_FEE_INVALID)
 */
public record ProductCreateRequest(
		Long categoryId,

		@NotBlank(message = "상품명을 입력해 주세요.")
		@Size(max = 200, message = "상품명은 200자 이하여야 합니다.")
		String name,

		@Size(max = 20000, message = "상품 설명은 20000자 이하여야 합니다.")
		String description,

		@NotNull(message = "가격을 입력해 주세요.")
		@PositiveOrZero(message = "가격은 0 이상이어야 합니다.")
		@Max(value = ValidationPatterns.MAX_PRICE, message = "가격이 너무 큽니다.")
		Long basePrice,

		@PositiveOrZero(message = "정가는 0 이상이어야 합니다.")
		@Max(value = ValidationPatterns.MAX_PRICE, message = "정가가 너무 큽니다.")
		Long listPrice,

		Boolean priceVisible,

		@Size(max = 100, message = "브랜드는 100자 이하여야 합니다.")
		String brand,

		@Size(max = 10, message = "인증은 10개 이하로 지정해 주세요.")
		List<@NotNull(message = "인증 값을 확인해 주세요.") Certification> certifications,

		@Min(value = 0, message = "추천 점수는 0 이상이어야 합니다.")
		@Max(value = 1_000_000, message = "추천 점수는 100만 이하여야 합니다.")
		Integer recommendScore,

		ProductStatus status,

		List<@Valid ProductSkuRequest> skus,

		@Pattern(regexp = ProductDetailFields.PRODUCT_CODE, message = "상품 코드는 영문·숫자로 시작하고 영문·숫자·-·_ 50자 이내입니다.")
		String productCode,

		@Size(max = 100, message = "모델명은 100자 이하여야 합니다.")
		String modelName,

		@Size(max = 300, message = "요약은 300자 이하여야 합니다.")
		String summary,

		@Size(max = 50, message = "원산지는 50자 이하여야 합니다.")
		String countryOfOrigin,

		@Size(max = 100, message = "배송 예정 안내는 100자 이하여야 합니다.")
		String shippingEstimate,

		ProductDescriptionFormat descriptionFormat,

		@Size(max = 20, message = "사양은 20줄까지입니다.")
		List<@NotNull(message = "사양을 확인해 주세요.") @Valid ProductSpecificationRequest> specifications,

		Boolean featured,

		Boolean todayDeal,

		@Positive(message = "발주처를 확인해 주세요.")
		Long supplierId,

		ShippingFeeType shippingFeeType,

		@PositiveOrZero(message = "배송비는 0원 이상이어야 합니다.")
		@Max(value = 1_000_000, message = "배송비는 100만 원 이하로 입력해 주세요.")
		Long shippingFee,

		@Positive(message = "무료배송 기준 금액은 1원 이상이어야 합니다.")
		@Max(value = ValidationPatterns.MAX_PRICE, message = "무료배송 기준 금액이 너무 큽니다.")
		Long freeShippingThreshold,

		// 예전 방식의 이미지 주소. 무시하면 이미지만 빠진 채 저장되므로 400으로 알린다(#305).
		@Schema(hidden = true)
		@Null(message = ProductDetailFields.IMAGE_AS_FILE)
		Object imageUrl,

		@Schema(hidden = true)
		@Null(message = ProductDetailFields.IMAGE_AS_FILE)
		Object images)
		implements ProductDetailFields {
}
