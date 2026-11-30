package com.example.shopping.domain.order.dto.request;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import com.example.shopping.domain.payment.gateway.RefundBank;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/** 환불 계좌 은행 코드가 RefundBank(GET /api/v1/refund-banks) 중 하나인지(#241). 비어 있으면 @NotBlank가 따로 확인한다. */
@Documented
@Target({ ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER, ElementType.ANNOTATION_TYPE })
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = RefundBankCode.Validator.class)
public @interface RefundBankCode {

	String message() default "환불받을 은행은 은행 목록(GET /api/v1/refund-banks)의 code로 보내 주세요.";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

	class Validator implements ConstraintValidator<RefundBankCode, String> {

		@Override
		public boolean isValid(String value, ConstraintValidatorContext context) {
			return value == null || value.isBlank() || RefundBank.isKnown(value);
		}
	}
}
