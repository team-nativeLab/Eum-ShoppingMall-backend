package com.example.shopping.domain.product.dto.request;

import java.util.Optional;

import com.example.shopping.global.request.NullableTextDeserializer;
import com.example.shopping.global.validation.ValidationPatterns;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 옵션 이름·가격·사진을 바꾼다. 재고 변경은 입고·재고 조정 API로 처리한다.
 *
 * @param optionName 옵션 이름(100자 이하). 옵션 그룹이 없어 조합은 이름에 쓴다(예: 블랙 / L)
 * @param price      옵션 판매가(원). 기본가에 더하는 금액이 아니라 장바구니·주문에 그대로 쓰는 최종 단가다.
 * @param imageUrl   옵션 사진 주소(500자 이하). 보내지 않으면 그대로 두고, null(또는 빈 문자열)을 보내면 지운다.
 *                   업로드 API(POST /api/v1/uploads)가 돌려준 주소만 받고, 다른 주소는 400(INVALID_IMAGE_URL)이다.
 */
public record SkuUpdateRequest(
		@NotBlank(message = "옵션 이름을 입력해 주세요.")
		@Size(max = 100, message = "옵션 이름은 100자 이하여야 합니다.")
		String optionName,

		@NotNull(message = "옵션 가격을 입력해 주세요.")
		@PositiveOrZero(message = "옵션 가격은 0 이상이어야 합니다.")
		@Max(value = ValidationPatterns.MAX_PRICE, message = "옵션 가격이 너무 큽니다.")
		Long price,

		@Schema(type = "string", maxLength = 500)
		@JsonDeserialize(using = NullableTextDeserializer.class)
		Optional<@Size(max = 500, message = "이미지 주소는 500자 이하여야 합니다.") String> imageUrl) {
}
