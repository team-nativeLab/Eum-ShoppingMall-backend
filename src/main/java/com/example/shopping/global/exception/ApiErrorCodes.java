package com.example.shopping.global.exception;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * API가 실제로 보내는 오류 코드(#265). Swagger 실패 응답에 상태코드별로 붙고, 코드마다 예시가 생긴다(OpenApiConfig).
 * 상태코드는 ErrorCode에 정한 값을 쓰므로 실제 응답과 어긋나지 않는다. 서비스가 던지는 코드를 바꾸면 여기도 함께 고친다.
 * <ul>
 * <li>공통 응답(입력값 400 INVALID_INPUT, 로그인 401 UNAUTHORIZED, 관리자 403 FORBIDDEN, 요청 제한 429)은 따로 적지 않아도 붙는다.</li>
 * <li>이 표시를 단 API에는 경로 변수로 짐작하는 404를 붙이지 않는다. 404를 보내면 그 코드(예: CART_ITEM_NOT_FOUND)를 적는다.</li>
 * </ul>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ApiErrorCodes {

	/** 이 API가 보내는 오류 코드 */
	ErrorCode[] value();
}
