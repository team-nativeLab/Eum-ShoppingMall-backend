package com.example.shopping.domain.product.dto.request;

import com.example.shopping.global.validation.ValidationPatterns;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 상품 등록 때 함께 만드는 옵션
 *
 * @param optionName 옵션 이름(100자 이하). 옵션 그룹이 없어 조합은 이름에 쓴다(예: 블랙 / L)
 * @param price      옵션 판매가(원). 기본가에 더하는 금액이 아니라 장바구니·주문에 그대로 쓰는 최종 단가다.
 * @param stock      재고 수량
 * @param imageUrl   옵션 사진 주소(500자 이하). 업로드 API(POST /api/v1/uploads)가 돌려준 주소만 받고, 다른 주소는
 *                   400(INVALID_IMAGE_URL)이다. 없으면 생략하거나 null
 */
public record ProductSkuRequest(
		@NotBlank(message = "옵션 이름을 입력해 주세요.")
		@Size(max = 100, message = "옵션 이름은 100자 이하여야 합니다.")
		String optionName,

		@NotNull(message = "옵션 가격을 입력해 주세요.")
		@PositiveOrZero(message = "옵션 가격은 0 이상이어야 합니다.")
		@Max(value = ValidationPatterns.MAX_PRICE, message = "옵션 가격이 너무 큽니다.")
		Long price,

		@NotNull(message = "재고를 입력해 주세요.")
		@PositiveOrZero(message = "재고는 0 이상이어야 합니다.")
		Integer stock,

		@Size(max = 500, message = "이미지 주소는 500자 이하여야 합니다.")
		String imageUrl) {
}
