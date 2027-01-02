package com.example.shopping.domain.product.dto.request;

import com.example.shopping.domain.product.entity.Supplier;
import com.example.shopping.domain.product.entity.SupplierOrderChannel;
import com.example.shopping.global.validation.ValidationPatterns;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 발주처 등록·수정(전체 수정, #208).
 *
 * @param companyName  회사명(100자 이하)
 * @param contactName  담당자 이름(50자 이하)
 * @param contactPhone 담당자 연락처(예: 02-1234-5678, 010-1234-5678)
 * @param contactEmail 담당자 이메일(100자 이하)
 * @param orderChannel 주문(발주) 정보를 받는 방식. EMAIL이면 orderEmail, FAX면 orderFax가 필요하다.
 * @param orderEmail   주문을 받을 이메일. 수신 방식이 EMAIL이 아니면 저장하지 않는다.
 * @param orderFax     주문을 받을 팩스 번호. 수신 방식이 FAX가 아니면 저장하지 않는다.
 * @param address      한 줄 주소(200자 이하, 호환용). 새 화면은 postalCode·address1·address2를 보내고 이 값은 빼도 된다
 *                     (나눈 주소를 비워 둔 채 빼면 저장된 한 줄 주소는 그대로다).
 *                     나눈 주소 없이 이 값만 다르게 보내면 저장된 나눈 주소는 맞지 않으므로 비운다.
 * @param memo         관리자 메모. 없으면 빈 문자열
 * @param orderDeadlineDays 발주 수집 마감 기한(일, 정수 1~14). 보내지 않으면 새 발주처는 2일, 수정은 지금 값 그대로
 * @param autoOrderEnabled  수집 창이 닫히면 발주 관리에서 자동 발주 대상(auto_target)으로 표시할지. 실제로 발주를 보내지는 않는다.
 *                          보내지 않으면 새 발주처는 false, 수정은 지금 값 그대로
 * @param postalCode   우편번호(숫자 5자리, #313). 보내지 않거나 null이면 지금 값 그대로, 빈 문자열이면 지운다.
 * @param address1     기본 주소(200자 이하, #313). 보내지 않거나 null이면 지금 값 그대로, 빈 문자열이면 지운다.
 * @param address2     상세 주소(200자 이하, #313). 보내지 않거나 null이면 지금 값 그대로, 빈 문자열이면 지운다.
 */
public record SupplierRequest(
		@NotBlank(message = "회사명을 입력해 주세요.")
		@Size(max = 100, message = "회사명은 100자 이하여야 합니다.")
		String companyName,

		@NotBlank(message = "담당자 이름을 입력해 주세요.")
		@Size(max = 50, message = "담당자 이름은 50자 이하여야 합니다.")
		String contactName,

		@NotBlank(message = "담당자 연락처를 입력해 주세요.")
		@Pattern(regexp = ValidationPatterns.PHONE, message = "연락처 형식이 올바르지 않습니다.")
		String contactPhone,

		@NotBlank(message = "담당자 이메일을 입력해 주세요.")
		@Email(message = "이메일 형식이 올바르지 않습니다.")
		@Pattern(regexp = ValidationPatterns.ASCII_EMAIL, message = "이메일은 영문·숫자·기호로만 입력해 주세요.")
		@Size(max = 100, message = "이메일은 100자 이하여야 합니다.")
		String contactEmail,

		@NotNull(message = "주문 수신 방식을 골라 주세요.")
		SupplierOrderChannel orderChannel,

		@Email(message = "주문 수신 이메일 형식이 올바르지 않습니다.")
		@Pattern(regexp = "^$|" + ValidationPatterns.ASCII_EMAIL, message = "이메일은 영문·숫자·기호로만 입력해 주세요.")
		@Size(max = 100, message = "주문 수신 이메일은 100자 이하여야 합니다.")
		String orderEmail,

		@Pattern(regexp = ValidationPatterns.PHONE_OR_EMPTY, message = "팩스 번호 형식이 올바르지 않습니다.")
		String orderFax,

		@Size(max = 200, message = "주소는 200자 이하여야 합니다.")
		String address,

		@Size(max = 1000, message = "메모는 1,000자 이하여야 합니다.")
		String memo,

		@Min(value = Supplier.MIN_ORDER_DEADLINE_DAYS, message = "발주 마감 기한은 1~14일 사이의 정수로 입력해 주세요.")
		@Max(value = Supplier.MAX_ORDER_DEADLINE_DAYS, message = "발주 마감 기한은 1~14일 사이의 정수로 입력해 주세요.")
		Integer orderDeadlineDays,

		Boolean autoOrderEnabled,

		@Pattern(regexp = "^$|^\\d{5}$", message = "우편번호는 숫자 5자리여야 합니다.")
		String postalCode,

		@Size(max = 200, message = "주소는 200자 이하여야 합니다.")
		String address1,

		@Size(max = 200, message = "상세 주소는 200자 이하여야 합니다.")
		String address2) {
}
