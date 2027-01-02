package com.example.shopping.domain.home.dto.request;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.util.StringUtils;

import com.example.shopping.domain.home.entity.PopupDisplayMode;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/**
 * 사진이 없는 팝업은 제목과 본문이 모두 있어야 한다(#307). 사진만 보여 주는 팝업(IMAGE_ONLY, #313)은 사진이 있어야 한다.
 * 빠진 항목마다 그 필드 이름으로 알려 준다.
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = PopupTextOrImage.TextOrImageValidator.class)
public @interface PopupTextOrImage {

	String message() default "사진이 없는 팝업은 제목과 내용을 입력해 주세요.";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

	class TextOrImageValidator implements ConstraintValidator<PopupTextOrImage, PopupRequest> {

		@Override
		public boolean isValid(PopupRequest request, ConstraintValidatorContext context) {
			if (request == null || StringUtils.hasText(request.imageUrl())) {
				return true;
			}
			context.disableDefaultConstraintViolation();
			if (request.displayMode() == PopupDisplayMode.IMAGE_ONLY) {
				return require(request.imageUrl(), "imageUrl", "사진만 보여 주는 팝업은 사진을 올려 주세요.", context);
			}
			boolean title = require(request.title(), "title", "팝업 제목을 입력해 주세요.", context);
			boolean body = require(request.body(), "body", "팝업 내용을 입력해 주세요.", context);
			return title && body;
		}

		private static boolean require(String value, String field, String message, ConstraintValidatorContext context) {
			if (StringUtils.hasText(value)) {
				return true;
			}
			context.buildConstraintViolationWithTemplate(message).addPropertyNode(field).addConstraintViolation();
			return false;
		}
	}
}
