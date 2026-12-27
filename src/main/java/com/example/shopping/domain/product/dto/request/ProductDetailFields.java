package com.example.shopping.domain.product.dto.request;

import java.util.List;

import com.example.shopping.domain.product.entity.ProductDescriptionFormat;

/**
 * 상품 등록·수정 요청에 함께 있는 상세 화면 정보(#198). 수정에서는 null인 항목을 바꾸지 않고, 글은 빈 문자열을 주면 지우며,
 * 사양은 보낸 목록으로 통째로 바꾼다. 이미지는 요청 본문이 아니라 multipart의 images 파일로 받는다(#285).
 */
public interface ProductDetailFields {

	/** 이미지 주소(imageUrl·images)를 JSON으로 보냈을 때의 안내. 이미지는 파일로만 받는다(#285, #305). */
	String IMAGE_AS_FILE = "이미지 주소는 받지 않습니다. 이미지 파일을 multipart/form-data의 images로 보내 주세요.";

	/** 상품 코드. 다른 상품과 겹치면 409(PRODUCT_CODE_DUPLICATED) */
	String productCode();

	String modelName();

	/** 목록·상세 위쪽의 한 줄 요약 */
	String summary();

	String countryOfOrigin();

	/** 배송 예정 안내(예: 평일 기준 2~3일 이내 출고) */
	String shippingEstimate();

	/** 상품 설명의 서식. 등록할 때 없으면 PLAIN */
	ProductDescriptionFormat descriptionFormat();

	/** 사양 표(20줄까지) */
	List<ProductSpecificationRequest> specifications();

	/** 상품 코드 형식. 영문·숫자로 시작하고 영문·숫자·-·_ 50자 이내. 수정에서 빈 문자열은 지운다는 뜻이다. */
	String PRODUCT_CODE = "^$|^[0-9A-Za-z][0-9A-Za-z_-]{0,49}$";
}
