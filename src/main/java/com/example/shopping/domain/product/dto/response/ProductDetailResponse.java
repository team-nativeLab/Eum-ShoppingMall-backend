package com.example.shopping.domain.product.dto.response;

import java.util.List;

import com.example.shopping.domain.product.entity.Product;
import com.example.shopping.domain.product.entity.ProductDescriptionFormat;
import com.example.shopping.domain.product.entity.ProductSku;
import com.example.shopping.domain.product.entity.ProductStatus;
import com.example.shopping.domain.product.entity.ShippingFeeType;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * price·listPrice는 금액 미표시 상품이면 null (옵션 가격도 함께 숨긴다)
 * 옵션은 이름 하나뿐인 한 목록이다(옵션 그룹 없음). 옵션 그룹을 그리는 화면은 skus를 옵션 하나짜리 그룹으로 보여 준다.
 * soldOut인 옵션은 고를 수 없게 하고, 옵션이 하나면 고르는 칸 없이 그 옵션을 쓴다.
 * 배송비는 상품마다 없고 쇼핑몰 공통 정책(GET /api/v1/shipping-policy: shippingFee, freeShippingThreshold)이다.
 * 상품별 구매 안내(구매 공지)는 없다. 상품 상세의 배송·교환·반품 안내는 쇼핑몰 공통 문서
 * GET /api/v1/legal-documents/shipping(body)을 보여 주고, 등록 전이라 404(LEGAL_DOCUMENT_NOT_FOUND)면 그 칸을 숨긴다.
 *
 * @param id                상품 ID
 * @param categoryId        카테고리 ID. 없으면 null
 * @param name              상품명
 * @param brand             브랜드 이름. 없으면 null
 * @param description       상품 설명. 재입력이 필요한 손상 설명은 고객에게 노출하지 않아 null로 준다. 서식은 descriptionFormat
 * @param imageUrl          대표 이미지. 없으면 null. 갤러리가 있으면 첫 이미지와 같다.
 * @param price             판매가(원). 판매 중인 옵션 중 가장 낮은 가격이고 옵션이 없으면 대표 판매가다(#305). 주문 단가는 고른 옵션의 가격(skus[].price)이다. 금액 미표시 상품이면 null
 * @param listPrice         정가. 없으면 null
 * @param priceVisible      금액 공개 여부. false면 주문 대신 견적 문의로 안내한다.
 * @param certifications    받은 안전 인증
 * @param status            판매 상태. ON_SALE(판매중), SOLD_OUT(품절)
 * @param soldOut           품절이면 true (품절로 지정했거나 모든 옵션의 재고가 없음)
 * @param skus              판매하는 옵션 목록. 장바구니 담기·주문에 옵션 ID(skuId)를 보낸다.
 * @param rating            보이는 리뷰의 평균 별점(소수 첫째 자리). 리뷰가 없으면 null
 * @param reviewCount       보이는 리뷰 수
 * @param modelName         모델명. 없으면 null
 * @param summary           한 줄 요약. 없으면 null
 * @param countryOfOrigin   원산지. 없으면 null
 * @param shippingEstimate  이 상품의 배송 예정 문구(예: 평일 기준 2~3일 이내 출고). 없으면 null
 * @param descriptionFormat 설명 서식(PLAIN, RICH_V1). 화면은 어느 쪽이든 텍스트로만 그린다.
 * @param images            상세 갤러리(순서대로). 없으면 빈 배열
 * @param specifications    사양 표(순서대로). 없으면 빈 배열
 * @param featured          베스트 상품으로 지정했는지(#207)
 * @param todayDeal         오늘의 상품으로 지정했는지(#207)
 * @param shippingFeeType       배송비 방식(#283). DEFAULT면 쇼핑몰 기본 배송비 정책(GET /api/v1/shipping-policy)을 따르고
 *                              다른 DEFAULT 상품과 금액을 합쳐 무료배송을 정한다. FREE(무료), FIXED(이 상품만 shippingFee),
 *                              CONDITIONAL_FREE(이 상품 금액이 freeShippingThreshold 이상이면 무료, 아니면 shippingFee).
 *                              FIXED·CONDITIONAL_FREE는 같은 상품의 옵션을 묶어 한 번 받는다. 제주·도서산간 추가 배송비는 주문마다 한 번 더한다
 * @param shippingFee           이 상품의 배송비(원). FIXED·CONDITIONAL_FREE가 아니면 null
 * @param freeShippingThreshold 이 상품의 무료배송 기준(원). CONDITIONAL_FREE가 아니면 null
 */
public record ProductDetailResponse(Long id, Long categoryId, String name, String brand, String description,
		String imageUrl, Long price, Long listPrice, boolean priceVisible,
		List<CertificationResponse> certifications, ProductStatus status, boolean soldOut, List<SkuResponse> skus,
		Double rating, int reviewCount, String modelName, String summary, String countryOfOrigin,
		String shippingEstimate, ProductDescriptionFormat descriptionFormat, List<ProductDetailInfo.Image> images,
		List<ProductDetailInfo.Specification> specifications, boolean featured, boolean todayDeal,
		ShippingFeeType shippingFeeType, Long shippingFee, Long freeShippingThreshold) {

	/**
	 * 상품 옵션(SKU). 고객 응답에는 재고 수량을 주지 않고 품절 여부(soldOut)만 준다. 판매를 멈춘(비활성) 옵션은 빠진다.
	 *
	 * @param id         옵션(SKU) ID. 장바구니 담기·주문에 보낸다.
	 * @param optionName 옵션 이름
	 * @param price      옵션 판매가(원). 최종 단가다. 상품 기본가(price)에 더하는 금액이 아니므로 기본가 + 옵션가로 계산하지 않는다.
	 *                   장바구니·주문 금액은 이 값 × 수량이다. 금액 미표시 상품이면 null
	 * @param soldOut    이 옵션의 재고가 0 이하인지(재고 수량 stock ≤ 0). 품절 옵션은 고를 수 없게 한다. 주문할 때 서버가 재고를 다시 확인해
	 *                   부족하면 409(OUT_OF_STOCK)다.
	 * @param imageUrl   옵션 사진 주소. 없으면 null이고, 그때는 상품 이미지를 보여 준다.
	 */
	@Schema(name = "ProductSkuResponse")
	public record SkuResponse(Long id, String optionName, Long price, boolean soldOut, String imageUrl) {

		static SkuResponse of(ProductSku sku, boolean priceVisible) {
			return new SkuResponse(sku.getId(), sku.getOptionName(), priceVisible ? sku.getPrice() : null,
					sku.getStock() <= 0, sku.getImageUrl());
		}
	}

	public static ProductDetailResponse from(Product product) {
		List<SkuResponse> skus = product.getActiveSkus().stream()
				.map(sku -> SkuResponse.of(sku, product.isPriceVisible()))
				.toList();
		Long categoryId = product.getCategory() == null ? null : product.getCategory().getId();
		return new ProductDetailResponse(product.getId(), categoryId, product.getName(), product.getBrand(),
				customerDescription(product.getDescription()), product.getImageUrl(), product.getDisplayPrice(),
				product.getDisplayListPrice(), product.isPriceVisible(),
				CertificationResponse.listOf(product.getCertifications()), product.getStatus(), product.isSoldOut(),
				skus, product.getRating(), product.getReviewCount(), product.getModelName(), product.getSummary(),
				product.getCountryOfOrigin(), product.getShippingEstimate(), product.getDescriptionFormat(),
				ProductDetailInfo.images(product), ProductDetailInfo.specifications(product), product.isFeatured(),
				product.isTodayDeal(), product.getShippingFeeType(), product.getShippingFee(),
				product.getFreeShippingThreshold());
	}

	private static String customerDescription(String description) {
		return description != null && description.startsWith("[관리자 재입력 필요]") ? null : description;
	}
}
