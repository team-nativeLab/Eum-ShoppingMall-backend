package com.example.shopping.domain.product.dto.response;

import java.time.LocalDateTime;
import java.util.List;

import com.example.shopping.domain.product.entity.Product;
import com.example.shopping.domain.product.entity.ProductDescriptionFormat;
import com.example.shopping.domain.product.entity.ProductSku;
import com.example.shopping.domain.product.entity.ProductStatus;
import com.example.shopping.domain.product.entity.ShippingFeeType;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 관리자에게는 금액 미표시 상품의 가격과 옵션별 재고 수량도 그대로 보여준다.
 *
 * @param id                상품 ID
 * @param categoryId        카테고리 ID. 없으면 null
 * @param name              상품명
 * @param brand             브랜드 이름. 없으면 null
 * @param description       상품 설명. 입력하지 않았으면 빈 문자열. 서식은 descriptionFormat
 * @param imageUrl          대표 이미지. 없으면 null
 * @param basePrice         대표 판매가(원). 목록·상세의 가격 표시, 가격순 정렬, 할인 표시(정가와 비교)에 쓴다. 주문 단가는 옵션 가격이다.
 * @param listPrice         정가. 없으면 null
 * @param priceVisible      금액 공개 여부. false면 고객에게 금액을 숨기고 견적 문의로 받는다.
 * @param certifications    받은 안전 인증
 * @param recommendScore    추천순 정렬 점수 (클수록 앞)
 * @param salesCount        누적 판매 수량 (인기순 정렬 기준)
 * @param status            판매·노출 상태(하나로 관리). ON_SALE(보이고 주문 가능), SOLD_OUT(보이지만 품절 표시, 주문 불가), HIDDEN(고객에게 숨김), DELETED(삭제됨)
 * @param skus              옵션 목록. 삭제(판매 중지)한 옵션도 들어 있다.
 * @param createdAt         등록 시각
 * @param updatedAt         마지막 수정 시각
 * @param productCode       상품 코드. 없으면 null
 * @param modelName         모델명. 없으면 null
 * @param summary           한 줄 요약. 없으면 null
 * @param countryOfOrigin   원산지. 없으면 null
 * @param shippingEstimate  이 상품의 배송 예정 문구. 없으면 null
 * @param descriptionFormat 상품 설명 서식. PLAIN(평문), RICH_V1(제한된 서식)
 * @param images            상세 갤러리. 첫 이미지가 대표 이미지(imageUrl)다.
 * @param specifications    사양 표(순서대로)
 * @param featured          베스트 상품으로 지정했는지
 * @param todayDeal         오늘의 상품으로 지정했는지
 * @param supplierId        발주처 ID. 없으면 null
 * @param shippingFeeType       상품별 배송비 방식(#283). DEFAULT(쇼핑몰 기본 정책), FREE(무료), FIXED(고정 배송비),
 *                              CONDITIONAL_FREE(이 상품 금액이 기준 이상이면 무료)
 * @param shippingFee           상품별 배송비(원). FIXED·CONDITIONAL_FREE가 아니면 null
 * @param freeShippingThreshold 조건부 무료 기준(원). CONDITIONAL_FREE가 아니면 null
 */
public record AdminProductDetailResponse(Long id, Long categoryId, String name, String brand, String description,
		String imageUrl, long basePrice, Long listPrice, boolean priceVisible,
		List<CertificationResponse> certifications, int recommendScore, long salesCount, ProductStatus status,
		List<SkuResponse> skus, LocalDateTime createdAt, LocalDateTime updatedAt, String productCode,
		String modelName, String summary, String countryOfOrigin, String shippingEstimate,
		ProductDescriptionFormat descriptionFormat, List<ProductDetailInfo.Image> images,
		List<ProductDetailInfo.Specification> specifications, boolean featured, boolean todayDeal,
		Long supplierId, ShippingFeeType shippingFeeType, Long shippingFee, Long freeShippingThreshold) {

	/**
	 * 관리자 상품 옵션(SKU)
	 *
	 * @param id         옵션(SKU) ID
	 * @param optionName 옵션 이름(100자 이하). 옵션 그룹이 없어 조합은 이름에 쓴다(예: 블랙 / L)
	 * @param price      옵션 판매가(원). 최종 단가다. 상품 기본가(basePrice)에 더하는 금액이 아니며 장바구니·주문에 그대로 쓴다.
	 * @param stock      지금 주문할 수 있는 재고 수량(0~1,000,000,000). 주문을 만들 때 바로 차감하고(결제 전 예약 포함),
	 *                   결제 기한 만료·주문 취소 때 되돌리며, 재입고 처리한 반품 완료와 교환으로도 바뀐다. 0이면 고객 화면에서 품절(soldOut)이다.
	 *                   바꿀 때는 재고 조정 API(POST /api/v1/admin/products/{productId}/skus/{skuId}/stock-adjustments)를 쓴다.
	 * @param active     판매하는 옵션인지. 옵션을 삭제하면 false이고 고객 응답에서 빠진다.
	 * @param imageUrl   옵션 사진 주소. 없으면 null
	 */
	@Schema(name = "AdminProductSkuResponse")
	public record SkuResponse(Long id, String optionName, long price, int stock, boolean active, String imageUrl) {

		static SkuResponse from(ProductSku sku) {
			return new SkuResponse(sku.getId(), sku.getOptionName(), sku.getPrice(), sku.getStock(), sku.isActive(),
					sku.getImageUrl());
		}
	}

	public static AdminProductDetailResponse from(Product product) {
		Long categoryId = product.getCategory() == null ? null : product.getCategory().getId();
		return new AdminProductDetailResponse(product.getId(), categoryId, product.getName(), product.getBrand(),
				product.getDescription() == null ? "" : product.getDescription(), product.getImageUrl(), product.getBasePrice(), product.getListPrice(),
				product.isPriceVisible(), CertificationResponse.listOf(product.getCertifications()),
				product.getRecommendScore(), product.getSalesCount(),
				product.getStatus(), product.getSkus().stream().map(SkuResponse::from).toList(),
				product.getCreatedAt(), product.getUpdatedAt(), product.getProductCode(), product.getModelName(),
				product.getSummary(), product.getCountryOfOrigin(), product.getShippingEstimate(),
				product.getDescriptionFormat(), ProductDetailInfo.images(product),
				ProductDetailInfo.specifications(product), product.isFeatured(), product.isTodayDeal(),
				product.getSupplierId(), product.getShippingFeeType(), product.getShippingFee(),
				product.getFreeShippingThreshold());
	}
}
