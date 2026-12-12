package com.example.shopping.domain.order.controller;

import java.util.Arrays;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.shopping.domain.order.dto.request.OrderCancelRequest;
import com.example.shopping.domain.order.dto.request.OrderCreateRequest;
import com.example.shopping.domain.order.dto.request.OrderPreviewRequest;
import com.example.shopping.domain.order.dto.request.RefundAccountRequest;
import com.example.shopping.domain.order.dto.response.OrderCreateResponse;
import com.example.shopping.domain.order.dto.response.OrderDetailResponse;
import com.example.shopping.domain.order.dto.response.OrderPreviewResponse;
import com.example.shopping.domain.order.dto.response.OrderSummaryResponse;
import com.example.shopping.domain.order.dto.response.RefundAccountVerifyResponse;
import com.example.shopping.domain.order.dto.response.RefundBankResponse;
import com.example.shopping.domain.order.service.OrderCancelService;
import com.example.shopping.domain.order.service.OrderService;
import com.example.shopping.domain.payment.gateway.RefundAccount;
import com.example.shopping.domain.payment.gateway.RefundBank;
import com.example.shopping.global.exception.ApiErrorCodes;
import com.example.shopping.global.exception.BusinessException;
import com.example.shopping.global.exception.ErrorCode;
import com.example.shopping.global.response.ApiResponse;
import com.example.shopping.global.response.PageResponse;
import com.example.shopping.global.security.CurrentMember;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 주문 생성, 내 주문 조회, 주문 취소(회원), 환불 계좌 은행 목록·확인 */
@Tag(name = "주문")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class OrderController {

	private static final int IDEMPOTENCY_KEY_MAX_LENGTH = 100;

	private final OrderService orderService;
	private final OrderCancelService orderCancelService;

	/**
	 * WEB-015, 016 주문 생성. 주문할 옵션·수량과 배송지, 쓸 쿠폰·적립금을 함께 보낸다 (금액은 서버가 계산한다).
	 * 상품 쿠폰은 items[].memberCouponId, 주문 쿠폰은 memberCouponId로 보내고, 사업자 회원·첫 구매 할인은 서버가 알아서 넣는다(#283).
	 * 쿠폰을 쓸 수 없으면 409(COUPON_NOT_APPLICABLE·COUPON_MINIMUM_ORDER_NOT_MET), 남의·없는 쿠폰은 404(COUPON_NOT_FOUND),
	 * 적립금이 모자라면 409(POINTS_INSUFFICIENT)다. 상품 쿠폰을 주문 쿠폰 자리에(또는 반대로) 보내면 400(COUPON_TYPE_MISMATCH),
	 * 쓸 수 없는 상품이면 409(COUPON_TARGET_MISMATCH), 회원 유형이 맞지 않으면 409(COUPON_MEMBER_TARGET_MISMATCH),
	 * 쿠폰 설정에서 막은 조합이면 409(COUPON_NOT_COMBINABLE·COUPON_WITH_POINTS_NOT_ALLOWED), 주문서를 연 뒤 다른 주문이 먼저
	 * 첫 구매 할인을 받았으면 409(FIRST_PURCHASE_DISCOUNT_UNAVAILABLE, 주문서를 다시 불러 금액을 보여 준다)다.
	 * 주문 버튼을 여러 번 눌러도 주문이 하나만 생기도록 Idempotency-Key 헤더에 주문 시도마다 새 UUID를 넣어 보낸다.
	 *
	 * @param idempotencyKey 주문 시도마다 새로 만든 UUID(100자 이하). 같은 키로 다시 보내도 주문은 하나만 생긴다.
	 *                       키는 회원마다 따로 보고 주문에 저장해 만료되지 않는다. 같은 키로 다시 보내면 본문이 달라도 새로 만들지 않고
	 *                       처음 만든 주문을 그대로 돌려준다(201, 그 주문이 만료됐어도 같다). 같은 키로 동시에 보내 한쪽이
	 *                       409(CONCURRENT_UPDATE)를 받으면 같은 키로 다시 보내 처음 주문을 받는다.
	 */
	@PostMapping("/orders")
	@ResponseStatus(HttpStatus.CREATED)
	@ApiErrorCodes({ ErrorCode.POINTS_EXCEED_ORDER, ErrorCode.ORDER_PAYMENT_AMOUNT_TOO_SMALL,
			ErrorCode.ORDER_AMOUNT_TOO_LARGE, ErrorCode.ACCOUNT_SUSPENDED, ErrorCode.SKU_NOT_FOUND,
			ErrorCode.COUPON_NOT_FOUND, ErrorCode.PRICE_HIDDEN_PRODUCT, ErrorCode.PRODUCT_NOT_ON_SALE,
			ErrorCode.OUT_OF_STOCK, ErrorCode.ORDER_AMOUNT_INVALID, ErrorCode.COUPON_NOT_APPLICABLE,
			ErrorCode.COUPON_MINIMUM_ORDER_NOT_MET, ErrorCode.POINTS_INSUFFICIENT, ErrorCode.CONCURRENT_UPDATE,
			ErrorCode.COUPON_TYPE_MISMATCH, ErrorCode.COUPON_TARGET_MISMATCH, ErrorCode.COUPON_MEMBER_TARGET_MISMATCH,
			ErrorCode.COUPON_NOT_COMBINABLE, ErrorCode.COUPON_WITH_POINTS_NOT_ALLOWED,
			ErrorCode.FIRST_PURCHASE_DISCOUNT_UNAVAILABLE })
	public ApiResponse<OrderCreateResponse> createOrder(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
			@Valid @RequestBody OrderCreateRequest request) {
		if (idempotencyKey != null && idempotencyKey.length() > IDEMPOTENCY_KEY_MAX_LENGTH) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		String key = StringUtils.hasText(idempotencyKey) ? idempotencyKey.trim() : null;
		return ApiResponse.ok(orderService.createOrder(CurrentMember.id(jwt), key, request));
	}

	/**
	 * 주문서 금액 미리 계산(#256). 쿠폰·적립금·배송지를 바꿀 때마다 불러 상품 금액·할인·배송비·결제 금액을 보여 준다.
	 * 주문과 같은 확인을 하므로 쓸 수 없는 쿠폰(COUPON_NOT_APPLICABLE, COUPON_MINIMUM_ORDER_NOT_MET, COUPON_TYPE_MISMATCH,
	 * COUPON_TARGET_MISMATCH, COUPON_MEMBER_TARGET_MISMATCH, COUPON_NOT_COMBINABLE, COUPON_WITH_POINTS_NOT_ALLOWED), 모자란 적립금
	 * (POINTS_INSUFFICIENT, POINTS_EXCEED_ORDER), 100원 미만 결제(ORDER_PAYMENT_AMOUNT_TOO_SMALL)는 주문과 같은 오류다.
	 * 응답의 availableCoupons로 쿠폰 고르기 화면을 그린다(#283). 주문을 만들지 않고 재고·쿠폰·적립금도 잡지 않는다.
	 */
	@PostMapping("/orders/preview")
	@ApiErrorCodes({ ErrorCode.POINTS_EXCEED_ORDER, ErrorCode.ORDER_PAYMENT_AMOUNT_TOO_SMALL,
			ErrorCode.ORDER_AMOUNT_TOO_LARGE, ErrorCode.SKU_NOT_FOUND, ErrorCode.COUPON_NOT_FOUND,
			ErrorCode.PRICE_HIDDEN_PRODUCT, ErrorCode.PRODUCT_NOT_ON_SALE, ErrorCode.OUT_OF_STOCK,
			ErrorCode.ORDER_AMOUNT_INVALID, ErrorCode.COUPON_NOT_APPLICABLE, ErrorCode.COUPON_MINIMUM_ORDER_NOT_MET,
			ErrorCode.POINTS_INSUFFICIENT, ErrorCode.COUPON_TYPE_MISMATCH, ErrorCode.COUPON_TARGET_MISMATCH,
			ErrorCode.COUPON_MEMBER_TARGET_MISMATCH, ErrorCode.COUPON_NOT_COMBINABLE,
			ErrorCode.COUPON_WITH_POINTS_NOT_ALLOWED })
	public ApiResponse<OrderPreviewResponse> previewOrder(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody OrderPreviewRequest request) {
		return ApiResponse.ok(orderService.preview(CurrentMember.id(jwt), request));
	}

	/** WEB-020 내 주문 목록 */
	@GetMapping("/orders")
	public ApiResponse<PageResponse<OrderSummaryResponse>> orders(@AuthenticationPrincipal Jwt jwt,
			@PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
		return ApiResponse.ok(orderService.getMyOrders(CurrentMember.id(jwt), pageable));
	}

	/**
	 * WEB-017 주문 완료·상세. 본인 주문만 조회된다.
	 *
	 * @param orderNo 주문번호
	 */
	@GetMapping("/orders/{orderNo}")
	public ApiResponse<OrderDetailResponse> order(@AuthenticationPrincipal Jwt jwt, @PathVariable String orderNo) {
		return ApiResponse.ok(orderService.getMyOrder(CurrentMember.id(jwt), orderNo));
	}

	/**
	 * 주문 취소. 배송 전(결제완료·상품준비중)인 본인 주문을 전액 환불한다.
	 *
	 * 가상계좌로 입금까지 끝난 주문(주문 상세의 refundAccountRequired가 true)은 본문에 환불 계좌(refundAccount)를 보내야 한다(#241).
	 * 없으면 400(REFUND_ACCOUNT_REQUIRED), 예금주가 다르면 400(REFUND_ACCOUNT_HOLDER_MISMATCH)이다. 다른 결제 수단은 본문 없이 보낸다.
	 *
	 * @param orderNo 주문번호
	 */
	@PostMapping("/orders/{orderNo}/cancel")
	public ApiResponse<OrderDetailResponse> cancelOrder(@AuthenticationPrincipal Jwt jwt,
			@PathVariable String orderNo, @Valid @RequestBody(required = false) OrderCancelRequest request) {
		RefundAccount refundAccount = request == null || request.refundAccount() == null ? null
				: request.refundAccount().toRefundAccount();
		return ApiResponse.ok(orderCancelService.cancel(CurrentMember.id(jwt), orderNo, refundAccount));
	}

	/**
	 * 환불 계좌 은행 목록(#241, 로그인 없이). 환불 계좌 입력 화면의 은행 선택지로 쓰고, 고른 은행의 code를 bankCode로 보낸다.
	 */
	@GetMapping("/refund-banks")
	public ApiResponse<List<RefundBankResponse>> refundBanks() {
		return ApiResponse.ok(Arrays.stream(RefundBank.values()).map(RefundBankResponse::from).toList());
	}

	/**
	 * 환불 계좌 확인(#241, 토스페이먼츠 계좌인증). 취소를 보내기 전에 계좌번호와 예금주가 맞는지 화면에서 미리 확인할 때 쓴다.
	 * 취소할 때도 같은 확인을 하므로 꼭 부르지 않아도 된다. 남의 계좌 예금주를 알아보는 데 쓰지 못하게, 환불 계좌가 필요한 본인 주문
	 * (주문 상세의 refundAccountRequired와 cancellable이 모두 true)에만 쓸 수 있고 아니면 400(REFUND_ACCOUNT_NOT_REQUIRED)이다.
	 * 계좌인증 서비스를 켜지 않았으면 503(BANK_ACCOUNT_VERIFICATION_NOT_CONFIGURED)이니 확인 버튼을 숨기고 바로 취소를 보낸다.
	 * 은행 점검 시간(매일 23:30~00:30)에는 503(BANK_ACCOUNT_VERIFICATION_UNAVAILABLE)이니 확인 없이 취소를 보내면 된다
	 * (토스가 취소할 때 계좌를 확인한다). 은행·계좌번호가 틀리면 400(REFUND_ACCOUNT_INVALID)이다.
	 * 호출마다 계좌인증 비용이 들어 IP별로 요청을 제한한다.
	 *
	 * @param orderNo 주문번호
	 */
	@PostMapping("/orders/{orderNo}/refund-account/verify")
	public ApiResponse<RefundAccountVerifyResponse> verifyRefundAccount(@AuthenticationPrincipal Jwt jwt,
			@PathVariable String orderNo, @Valid @RequestBody RefundAccountRequest request) {
		return ApiResponse.ok(new RefundAccountVerifyResponse(
				orderCancelService.verifyRefundAccount(CurrentMember.id(jwt), orderNo, request.toRefundAccount())));
	}
}
