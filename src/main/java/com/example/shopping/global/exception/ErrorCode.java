package com.example.shopping.global.exception;

import org.springframework.http.HttpStatus;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 프론트와 공유하는 에러 코드. 이름(code)은 배포 후 바꾸지 않는다. */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

	// 공통
	INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다."),
	PRIVACY_CONSENT_REQUIRED(HttpStatus.BAD_REQUEST, "개인정보 수집·이용에 동의해 주세요."),
	UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증이 필요합니다."),
	LOGIN_REQUIRED(HttpStatus.UNAUTHORIZED, "로그인이나 회원가입을 해주세요."),
	TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "토큰이 만료되었습니다."),
	FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
	TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "요청이 많습니다. 잠시 후 다시 시도해 주세요."),
	SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "서버가 일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요."),
	CONCURRENT_UPDATE(HttpStatus.CONFLICT, "다른 요청이 먼저 처리되었습니다. 새로고침 후 다시 시도해 주세요."),
	INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다."),
	NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 주소를 찾을 수 없습니다."),
	METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),
	UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 요청 형식입니다."),
	FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "파일이 너무 큽니다. 5MB 이하의 파일만 올릴 수 있습니다."),
	REQUEST_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "요청 내용이 너무 큽니다."),
	INVALID_FILE(HttpStatus.BAD_REQUEST, "업로드할 수 없는 파일입니다. JPG, PNG, GIF, WEBP 이미지만 올릴 수 있습니다."),
	UPLOAD_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "이미지를 저장하지 못했습니다. 잠시 후 다시 시도해 주세요."),
	UPLOAD_NOT_FOUND(HttpStatus.NOT_FOUND, "업로드된 파일을 찾을 수 없습니다. 다시 업로드해 주세요."),
	PRESIGNED_UPLOAD_NOT_SUPPORTED(HttpStatus.NOT_IMPLEMENTED, "이 서버에서는 직접 업로드를 쓸 수 없습니다. 파일 업로드(POST /api/v1/uploads)를 사용해 주세요."),
	INVALID_IMAGE_URL(HttpStatus.BAD_REQUEST, "이미지 주소는 파일 업로드 API가 돌려준 주소만 쓸 수 있습니다."),
	UPLOAD_FILE_KEY_INVALID(HttpStatus.BAD_REQUEST, "붙일 수 없는 이미지입니다. 내가 올렸고 아직 다른 곳에 쓰지 않은 이미지(fileKey)만 붙일 수 있습니다. 올린 지 오래됐다면 다시 올려 주세요."),
	BANNER_NOT_FOUND(HttpStatus.NOT_FOUND, "배너를 찾을 수 없습니다."),
	POPUP_NOT_FOUND(HttpStatus.NOT_FOUND, "팝업을 찾을 수 없습니다."),
	CONTENT_NOT_FOUND(HttpStatus.NOT_FOUND, "콘텐츠를 찾을 수 없습니다."),
	INVALID_HOME_IMAGE_URL(HttpStatus.BAD_REQUEST, "홈 이미지는 파일 업로드 API가 돌려준 주소나 웹의 정적 이미지(/assets/...)만 쓸 수 있습니다."),
	HOME_ITEM_ID_DUPLICATED(HttpStatus.BAD_REQUEST, "같은 목록 안에 ID가 겹치는 항목이 있습니다."),
	HOME_FEATURED_PRODUCTS_FULL(HttpStatus.CONFLICT, "홈 베스트 상품은 100개까지입니다. 홈 편성에서 다른 베스트 상품을 빼 주세요."),

	// 회원
	EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 가입된 이메일입니다."),
	LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
	LOGIN_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "로그인 시도가 많아 잠시 제한되었습니다. 10분 후 다시 시도해 주세요."),
	ACCOUNT_SUSPENDED(HttpStatus.FORBIDDEN, "이용이 제한된 계정입니다."),
	ADMIN_MFA_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "로그인 확인 시간이 지났습니다. 처음부터 다시 로그인해 주세요."),
	ADMIN_MFA_CODE_INVALID(HttpStatus.UNAUTHORIZED, "인증 코드가 올바르지 않습니다. OTP 앱의 새 코드를 넣어 주세요."),
	ADMIN_MFA_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "인증 코드를 여러 번 틀려 잠시 제한되었습니다. 15분 후 다시 시도해 주세요."),
	ADMIN_MFA_SETUP_REQUIRED(HttpStatus.BAD_REQUEST, "OTP를 먼저 등록해 주세요."),
	ADMIN_MFA_ALREADY_ENABLED(HttpStatus.CONFLICT, "이미 OTP를 등록했습니다. 기기를 바꾸려면 최고 관리자에게 초기화를 요청해 주세요."),
	ADMIN_MFA_RESET_TARGET_INVALID(HttpStatus.CONFLICT, "OTP 초기화 대상은 일반 관리자여야 합니다."),
	SELF_ROLE_CHANGE_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "자기 권한은 바꿀 수 없습니다. 다른 최고 관리자에게 요청해 주세요."),
	MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."),
	BUSINESS_PROFILE_NOT_FOUND(HttpStatus.NOT_FOUND, "사업자 회원 신청 내역이 없습니다."),
	BUSINESS_REGISTRATION_NUMBER_INVALID(HttpStatus.BAD_REQUEST, "사업자등록번호를 다시 확인해 주세요."),
	ADDRESS_NOT_FOUND(HttpStatus.NOT_FOUND, "배송지를 찾을 수 없습니다."),
	ADDRESS_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "배송지는 10개까지 저장할 수 있습니다. 쓰지 않는 배송지를 지워 주세요."),
	CURRENT_PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "현재 비밀번호가 올바르지 않습니다."),
	PROFILE_PHONE_NOT_EDITABLE(HttpStatus.BAD_REQUEST, "연락처는 내 정보 수정에서 바꿀 수 없습니다. 이름만 보내 주세요."),
	PASSWORD_NOT_CHANGED(HttpStatus.BAD_REQUEST, "새 비밀번호가 현재 비밀번호와 같습니다."),
	ACCOUNT_HAS_ACTIVE_ORDERS(HttpStatus.CONFLICT, "진행 중인 주문이 있어 탈퇴할 수 없습니다."),
	EMAIL_VERIFICATION_REQUIRED(HttpStatus.BAD_REQUEST, "이메일 인증을 먼저 해 주세요. 인증 후 30분이 지났다면 다시 인증해 주세요."),
	VERIFICATION_CODE_INVALID(HttpStatus.BAD_REQUEST, "인증번호가 올바르지 않거나 만료되었습니다."),
	VERIFICATION_ATTEMPTS_EXCEEDED(HttpStatus.BAD_REQUEST, "인증번호를 여러 번 틀렸습니다. 인증번호를 다시 받아 주세요."),
	VERIFICATION_RESEND_TOO_SOON(HttpStatus.TOO_MANY_REQUESTS, "인증번호는 1분에 한 번만 받을 수 있습니다. 잠시 후 다시 시도해 주세요."),
	VERIFICATION_DAILY_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "인증번호 요청·입력 횟수가 하루 한도를 넘었습니다. 24시간 뒤에 다시 시도해 주세요."),
	VERIFICATION_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "인증번호를 여러 번 틀려 1시간 동안 인증할 수 없습니다. 1시간 뒤에 다시 시도해 주세요."),
	CAPTCHA_REQUIRED(HttpStatus.BAD_REQUEST, "여러 번 틀렸습니다. 로봇이 아님을 확인해 주세요."),
	CAPTCHA_INVALID(HttpStatus.BAD_REQUEST, "로봇이 아님을 확인하지 못했습니다. 다시 확인해 주세요."),
	CAPTCHA_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "로봇 확인을 할 수 없습니다. 잠시 후 다시 시도해 주세요."),
	EMAIL_SEND_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "메일을 보내지 못했습니다. 잠시 후 다시 시도해 주세요."),
	REFUND_ACCOUNT_REQUIRED(HttpStatus.BAD_REQUEST, "가상계좌로 결제한 주문은 환불받을 계좌를 입력해 주세요."),
	REFUND_ACCOUNT_HOLDER_MISMATCH(HttpStatus.BAD_REQUEST, "계좌번호와 예금주가 일치하지 않습니다."),
	REFUND_ACCOUNT_NOT_REQUIRED(HttpStatus.BAD_REQUEST, "환불 계좌가 필요한 주문이 아닙니다."),
	REFUND_ACCOUNT_INVALID(HttpStatus.BAD_REQUEST, "환불 계좌를 확인해 주세요. 은행·계좌번호·예금주가 맞는지, 입금할 수 있는 계좌인지 확인해 주세요."),
	BANK_ACCOUNT_VERIFICATION_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "계좌 확인을 쓸 수 없습니다."),
	BANK_ACCOUNT_VERIFICATION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "지금은 계좌를 확인할 수 없습니다. 은행 점검 시간(매일 23:30~00:30)이면 잠시 후 다시 시도해 주세요."),
	PASSWORD_NOT_SET(HttpStatus.BAD_REQUEST, "카카오·구글로 가입해 비밀번호가 없습니다. 비밀번호 찾기로 비밀번호를 정해 주세요."),

	// 소셜 로그인(#225)
	SOCIAL_PROVIDER_NOT_SUPPORTED(HttpStatus.BAD_REQUEST, "지원하지 않는 간편 로그인입니다."),
	SOCIAL_LOGIN_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "이 간편 로그인은 아직 쓸 수 없습니다."),
	SOCIAL_LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "간편 로그인을 확인하지 못했습니다. 처음부터 다시 시도해 주세요."),
	SOCIAL_PROVIDER_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "간편 로그인 서비스에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요."),
	SOCIAL_REDIRECT_URI_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "등록하지 않은 로그인 돌아올 주소입니다."),
	SOCIAL_EMAIL_REQUIRED(HttpStatus.BAD_REQUEST, "이메일 제공에 동의해야 가입할 수 있습니다. 동의 화면에서 이메일을 선택해 주세요."),
	SOCIAL_EMAIL_NOT_VERIFIED(HttpStatus.CONFLICT, "이미 가입된 이메일입니다. 이메일과 비밀번호로 로그인해 주세요."),
	SOCIAL_SIGNUP_TOKEN_INVALID(HttpStatus.BAD_REQUEST, "가입 시간이 지났습니다. 간편 로그인을 처음부터 다시 해 주세요."),
	SOCIAL_UNLINK_NOT_ALLOWED(HttpStatus.CONFLICT, "로그인할 방법이 하나도 남지 않아 연결을 끊을 수 없습니다. 비밀번호를 먼저 정해 주세요."),
	SOCIAL_ACCOUNT_NOT_LINKED(HttpStatus.NOT_FOUND, "연결하지 않은 간편 로그인입니다."),
	SOCIAL_ACCOUNT_CONFLICT(HttpStatus.CONFLICT, "이 이메일로 가입한 회원에 다른 계정이 이미 연결되어 있습니다. 이메일과 비밀번호로 로그인해 주세요."),
	SOCIAL_LINK_REQUEST_INVALID(HttpStatus.BAD_REQUEST, "웹은 인가 코드·돌아올 주소·code_verifier를, 앱은 카카오·구글 토큰만 보내 주세요."),
	SOCIAL_LINK_FAILED(HttpStatus.BAD_REQUEST, "카카오·구글 계정을 확인하지 못했습니다. 연결하기를 처음부터 다시 해 주세요."),
	SOCIAL_ACCOUNT_IN_USE(HttpStatus.CONFLICT, "이 간편 로그인 계정은 다른 회원에 연결되어 있습니다."),
	SOCIAL_ALREADY_LINKED(HttpStatus.CONFLICT, "같은 간편 로그인의 다른 계정이 이미 연결되어 있습니다. 연결을 끊은 뒤 다시 연결해 주세요."),

	// 상품
	PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "상품을 찾을 수 없습니다."),
	PRODUCT_CODE_DUPLICATED(HttpStatus.CONFLICT, "같은 상품 코드를 쓰는 상품이 이미 있습니다."),
	PRODUCT_SHIPPING_FEE_INVALID(HttpStatus.BAD_REQUEST, "고정·조건부 무료 배송은 배송비를, 조건부 무료 배송은 무료 기준 금액도 입력해 주세요."),
	PRODUCT_QUESTION_NOT_FOUND(HttpStatus.NOT_FOUND, "상품 문의를 찾을 수 없습니다."),
	PRODUCT_QUESTION_ANSWERED(HttpStatus.CONFLICT, "답변이 달린 문의는 지울 수 없습니다."),
	REVIEW_NOT_FOUND(HttpStatus.NOT_FOUND, "리뷰를 찾을 수 없습니다."),
	BRAND_NOT_FOUND(HttpStatus.NOT_FOUND, "브랜드를 찾을 수 없습니다."),
	BRAND_NAME_DUPLICATED(HttpStatus.CONFLICT, "같은 이름의 브랜드가 이미 있습니다."),
	SUPPLIER_NOT_FOUND(HttpStatus.NOT_FOUND, "발주처를 찾을 수 없습니다."),
	SUPPLIER_IN_USE(HttpStatus.CONFLICT, "상품에 연결된 발주처는 삭제할 수 없습니다. 상품의 발주처를 먼저 바꿔 주세요."),
	SUPPLIER_ORDER_CONTACT_REQUIRED(HttpStatus.BAD_REQUEST, "주문 수신 방식에 맞는 이메일이나 팩스 번호를 입력해 주세요."),
	REVIEW_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "배송이 끝난 주문의 상품만 리뷰를 쓸 수 있습니다."),
	REVIEW_ALREADY_WRITTEN(HttpStatus.CONFLICT, "이 주문 상품의 리뷰를 이미 썼습니다."),
	REVIEW_REPORT_NOT_FOUND(HttpStatus.NOT_FOUND, "리뷰 신고를 찾을 수 없습니다."),
	REVIEW_REPORT_DUPLICATED(HttpStatus.CONFLICT, "이미 신고한 리뷰입니다."),
	REVIEW_REPORT_OWN_REVIEW(HttpStatus.BAD_REQUEST, "내가 쓴 리뷰는 신고할 수 없습니다."),
	PRODUCT_NOT_ON_SALE(HttpStatus.CONFLICT, "판매 중인 상품이 아닙니다."),
	PRICE_HIDDEN_PRODUCT(HttpStatus.CONFLICT, "금액 미표시 상품은 주문할 수 없습니다. 견적 문의를 이용해 주세요."),
	OUT_OF_STOCK(HttpStatus.CONFLICT, "재고가 부족합니다."),
	SKU_NOT_FOUND(HttpStatus.NOT_FOUND, "상품 옵션을 찾을 수 없습니다."),
	STOCK_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "재고는 옵션당 10억 개를 넘을 수 없습니다."),
	CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "카테고리를 찾을 수 없습니다."),
	CATEGORY_NOT_EMPTY(HttpStatus.CONFLICT, "하위 카테고리나 소속 상품이 있어 삭제할 수 없습니다."),
	CATEGORY_SLUG_EXISTS(HttpStatus.CONFLICT, "이미 다른 카테고리가 쓰고 있는 주소 이름입니다."),

	// 장바구니
	CART_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "장바구니에 없는 상품입니다."),
	CART_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "장바구니에는 상품을 50종까지 담을 수 있습니다."),

	// 주문
	ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."),
	ORDER_EXPIRED(HttpStatus.GONE, "주문이 만료되었습니다."),
	INVALID_ORDER_STATUS(HttpStatus.CONFLICT, "현재 주문 상태에서는 처리할 수 없습니다."),
	INVOICE_REQUIRED(HttpStatus.BAD_REQUEST, "배송중으로 바꾸려면 택배사와 송장번호를 입력해 주세요."),
	ORDER_AMOUNT_INVALID(HttpStatus.CONFLICT, "결제할 금액이 없는 주문은 만들 수 없습니다."),
	ORDER_AMOUNT_TOO_LARGE(HttpStatus.BAD_REQUEST, "한 번에 결제할 수 있는 금액을 넘었습니다. 나눠서 주문해 주세요."),
	ORDER_PAYMENT_AMOUNT_TOO_SMALL(HttpStatus.BAD_REQUEST, "쿠폰·적립금을 뺀 결제 금액은 100원 이상이어야 합니다. 적립금 사용액을 줄여 주세요."),

	// 쿠폰·적립금(#256)
	COUPON_NOT_FOUND(HttpStatus.NOT_FOUND, "쿠폰을 찾을 수 없습니다."),
	COUPON_CODE_NOT_FOUND(HttpStatus.NOT_FOUND, "등록할 수 있는 쿠폰 코드가 아닙니다."),
	COUPON_CODE_DUPLICATED(HttpStatus.CONFLICT, "이미 다른 쿠폰이 쓰고 있는 코드입니다."),
	COUPON_IN_USE(HttpStatus.CONFLICT, "회원에게 발급한 쿠폰은 삭제할 수 없습니다. 중지로 바꿔 주세요."),
	COUPON_INVALID_PERIOD(HttpStatus.BAD_REQUEST, "쿠폰 종료일은 시작일보다 앞설 수 없습니다."),
	COUPON_INVALID_RATE(HttpStatus.BAD_REQUEST, "정률 할인은 100% 이하로 입력해 주세요."),
	COUPON_VALIDITY_DAYS_REQUIRED(HttpStatus.BAD_REQUEST, "발급일 기준 쿠폰은 유효기간(일)을 입력해 주세요."),
	COUPON_ALREADY_ISSUED(HttpStatus.CONFLICT, "이미 받은 쿠폰입니다."),
	COUPON_NOT_ISSUABLE(HttpStatus.CONFLICT, "지금 받을 수 없는 쿠폰입니다. 발급 기간이 아니거나 모두 발급되었습니다."),
	COUPON_NOT_APPLICABLE(HttpStatus.CONFLICT, "이 주문에 쓸 수 없는 쿠폰입니다. 이미 썼거나 기간이 지났거나 중지된 쿠폰입니다."),
	COUPON_MINIMUM_ORDER_NOT_MET(HttpStatus.CONFLICT, "상품 금액이 쿠폰의 최소 주문 금액보다 적습니다."),
	COUPON_TARGET_REQUIRED(HttpStatus.BAD_REQUEST, "쿠폰을 쓸 수 있는 상품이나 카테고리를 하나 이상 골라 주세요."),
	COUPON_MEMBER_TARGET_MISMATCH(HttpStatus.CONFLICT, "회원 유형(사업자·개인)이 맞지 않아 받거나 쓸 수 없는 쿠폰입니다."),
	COUPON_TARGET_MISMATCH(HttpStatus.CONFLICT, "이 상품에는 쓸 수 없는 쿠폰입니다."),
	COUPON_TYPE_MISMATCH(HttpStatus.BAD_REQUEST, "상품 쿠폰은 주문 상품에, 주문 쿠폰은 주문에 골라 주세요."),
	COUPON_NOT_COMBINABLE(HttpStatus.CONFLICT, "상품 쿠폰과 주문 쿠폰은 함께 쓸 수 없습니다."),
	COUPON_WITH_POINTS_NOT_ALLOWED(HttpStatus.CONFLICT, "쿠폰과 적립금은 함께 쓸 수 없습니다."),
	FIRST_PURCHASE_DISCOUNT_UNAVAILABLE(HttpStatus.CONFLICT, "첫 구매 할인을 받을 수 없는 주문입니다. 주문서를 다시 확인해 주세요."),
	POINTS_INSUFFICIENT(HttpStatus.CONFLICT, "보유 적립금이 부족합니다."),
	POINTS_EXCEED_ORDER(HttpStatus.BAD_REQUEST, "쿠폰 할인 후 상품 금액보다 많은 적립금을 쓸 수 없습니다."),
	POINTS_ZERO_AMOUNT(HttpStatus.BAD_REQUEST, "0원은 지급하거나 차감할 수 없습니다."),
	DISCOUNT_POLICY_INVALID(HttpStatus.BAD_REQUEST, "켠 할인은 할인 값을 1 이상으로, 카테고리 지정은 카테고리를 하나 이상 골라 주세요."),
	IDEMPOTENCY_KEY_REQUIRED(HttpStatus.BAD_REQUEST, "Idempotency-Key 헤더를 보내 주세요."),
	IDEMPOTENCY_KEY_INVALID(HttpStatus.BAD_REQUEST, "Idempotency-Key는 영문·숫자·._:-로 된 1~128자여야 합니다."),
	IDEMPOTENCY_KEY_CONFLICT(HttpStatus.CONFLICT, "이미 다른 요청에 사용한 Idempotency-Key입니다. 새 키를 만들어 주세요."),
	IDEMPOTENCY_KEY_NOT_FOUND(HttpStatus.NOT_FOUND, "이 Idempotency-Key로 처리한 요청이 없거나 보존 기간이 지났습니다."),

	// 취소·반품·교환 신청(#258)
	CLAIM_NOT_FOUND(HttpStatus.NOT_FOUND, "취소·반품·교환 신청을 찾을 수 없습니다."),
	CLAIM_NOT_ALLOWED(HttpStatus.CONFLICT, "지금 주문 상태에서는 신청할 수 없습니다. 취소는 배송 전, 반품·교환은 배송중·배송완료 주문만 신청할 수 있습니다."),
	CLAIM_IN_PROGRESS(HttpStatus.CONFLICT, "이 주문에 처리 중인 취소·반품·교환 신청이 있습니다. 처리가 끝난 뒤 다시 신청해 주세요."),
	CLAIM_RETURN_INFO_REQUIRED(HttpStatus.BAD_REQUEST, "회수 방법과 회수지를 입력해 주세요."),
	CLAIM_ITEMS_REQUIRED(HttpStatus.BAD_REQUEST, "신청할 상품과 수량을 선택해 주세요."),
	CLAIM_ITEM_INVALID(HttpStatus.BAD_REQUEST, "신청 상품을 확인해 주세요. 이 주문의 상품만 신청할 수 있습니다."),
	CLAIM_QUANTITY_EXCEEDED(HttpStatus.BAD_REQUEST, "신청 수량이 주문 수량(이미 반품한 수량 제외)보다 많습니다."),
	CLAIM_PARTIAL_CANCEL_NOT_SUPPORTED(HttpStatus.BAD_REQUEST, "일부 상품만 취소할 수는 없습니다. 주문 전체를 취소하거나 받은 뒤 반품을 신청해 주세요."),
	CLAIM_STATUS_CHANGE_NOT_ALLOWED(HttpStatus.CONFLICT, "지금 신청 상태에서는 바꿀 수 없습니다."),
	CLAIM_COMPLETE_SEPARATELY(HttpStatus.BAD_REQUEST, "완료는 완료 처리(POST /api/v1/admin/claims/{claimId}/complete)로 해 주세요."),
	CLAIM_REFUND_IN_PROGRESS(HttpStatus.CONFLICT, "환불을 처리하고 있는 신청입니다. 잠시 후 다시 확인해 주세요."),
	CLAIM_REFUND_PENDING_CONFIRMATION(HttpStatus.ACCEPTED, "환불 결과를 확인 중입니다. 잠시 후 신청 상세에서 확인해 주세요."),
	CLAIM_REFUND_FAILED(HttpStatus.BAD_GATEWAY, "환불에 실패했습니다. 잠시 후 다시 시도해 주세요."),
	CLAIM_WITHDRAW_NOT_ALLOWED(HttpStatus.CONFLICT, "접수 상태의 신청만 철회할 수 있습니다. 처리 중인 신청은 고객센터로 문의해 주세요."),
	CLAIM_INVOICE_NOT_ALLOWED(HttpStatus.CONFLICT, "이 신청에는 송장을 등록할 수 없습니다. 회수 송장은 반품·교환(고객은 직접 발송만), 교환 발송 송장은 교환에만 등록합니다."),
	CLAIM_EXCHANGE_OPTION_INVALID(HttpStatus.BAD_REQUEST, "교환할 옵션을 확인해 주세요. 교환 신청에서 같은 상품의 판매 중인 옵션 중 가격이 같은 옵션만 고를 수 있습니다."),
	CLAIM_EXCHANGE_OUT_OF_STOCK(HttpStatus.CONFLICT, "교환으로 보낼 옵션의 재고가 부족하거나 판매가 중지되었습니다."),
	ORDER_CANCEL_CLAIM_PENDING(HttpStatus.CONFLICT, "취소 신청이 있는 주문입니다. 신청을 먼저 완료하거나 거절한 뒤 발송해 주세요."),

	// 결제
	PAYMENT_AMOUNT_MISMATCH(HttpStatus.BAD_REQUEST, "결제 금액이 일치하지 않습니다."),
	PAYMENT_FAILED(HttpStatus.UNPROCESSABLE_CONTENT, "결제에 실패했습니다."),
	PAYMENT_IN_PROGRESS(HttpStatus.CONFLICT, "이미 결제가 진행 중이거나 완료된 주문입니다."),
	PAYMENT_PENDING_CONFIRMATION(HttpStatus.ACCEPTED, "결제 결과를 확인 중입니다. 잠시 후 주문 내역에서 확인해 주세요."),
	PAYMENT_WEBHOOK_UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "결제 웹훅 인증에 실패했습니다."),
	CANCEL_NOT_ALLOWED(HttpStatus.CONFLICT, "취소할 수 없는 상태입니다."),
	CANCEL_NOT_ALLOWED_AFTER_SHIPPING(HttpStatus.CONFLICT, "배송이 시작된 주문은 취소할 수 없습니다. 반품·교환 신청으로 처리해 주세요."),
	CANCEL_PENDING_CONFIRMATION(HttpStatus.ACCEPTED, "취소 결과를 확인 중입니다. 잠시 후 주문 내역에서 확인해 주세요."),
	CANCEL_FAILED(HttpStatus.BAD_GATEWAY, "결제 취소에 실패했습니다. 잠시 후 다시 시도해 주세요."),

	// 이벤트
	EVENT_NOT_FOUND(HttpStatus.NOT_FOUND, "이벤트를 찾을 수 없습니다."),
	INVALID_EVENT_PERIOD(HttpStatus.BAD_REQUEST, "종료 시각은 시작 시각보다 앞설 수 없습니다."),

	// 약관·정책 문서
	LEGAL_DOCUMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "문서를 찾을 수 없습니다."),
	LEGAL_DOCUMENT_LOCKED(HttpStatus.CONFLICT, "시행 중이거나 지난 공개 문서는 고칠 수 없습니다. 새 버전으로 등록해 주세요."),

	// 고객지원
	NOTICE_NOT_FOUND(HttpStatus.NOT_FOUND, "공지사항을 찾을 수 없습니다."),
	FAQ_NOT_FOUND(HttpStatus.NOT_FOUND, "FAQ를 찾을 수 없습니다."),
	INQUIRY_NOT_FOUND(HttpStatus.NOT_FOUND, "문의를 찾을 수 없습니다."),

	// 견적
	QUOTE_NOT_FOUND(HttpStatus.NOT_FOUND, "견적 문의를 찾을 수 없습니다.");

	private final HttpStatus status;
	private final String message;
}
