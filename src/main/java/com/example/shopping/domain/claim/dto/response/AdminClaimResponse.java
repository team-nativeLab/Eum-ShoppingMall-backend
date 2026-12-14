package com.example.shopping.domain.claim.dto.response;

import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Function;

import com.example.shopping.domain.claim.dto.response.ClaimResponse.AttachmentResponse;
import com.example.shopping.domain.claim.dto.response.ClaimResponse.ItemResponse;
import com.example.shopping.domain.claim.dto.response.ClaimResponse.ReturnAddressResponse;
import com.example.shopping.domain.claim.entity.ClaimRefundStatus;
import com.example.shopping.domain.claim.entity.ClaimReturnMethod;
import com.example.shopping.domain.claim.entity.ClaimStatus;
import com.example.shopping.domain.claim.entity.ClaimType;
import com.example.shopping.domain.claim.entity.OrderClaim;
import com.example.shopping.domain.history.dto.StatusHistoryResponse;
import com.example.shopping.domain.upload.service.FileStorage.TemporaryUrl;

/**
 * 관리자 취소·반품·교환 신청(#258). 고객 응답에 주문·회원 ID, 내부 메모, 환불 계산, 상태 이력을 더했다.
 *
 * @param id                  신청 ID
 * @param orderId             주문 ID(관리자 주문 API의 orderId)
 * @param orderNo             주문번호
 * @param memberId            신청한 회원 ID
 * @param type                CANCEL(취소), RETURN(반품), EXCHANGE(교환)
 * @param status              REQUESTED(접수), PROCESSING(처리 중), COMPLETED(완료), REJECTED(거절), WITHDRAWN(철회)
 * @param reason              신청 사유
 * @param description         상세 설명
 * @param items               신청한 품목
 * @param returnMethod        PICKUP(방문 회수), DIRECT(직접 발송). 취소면 null
 * @param returnAddress       회수지. 취소면 null
 * @param returnCourier          회수 택배사. 넣기 전이면 null
 * @param returnTrackingNumber   회수 송장번호. 넣기 전이면 null
 * @param exchangeCourier        교환 상품을 보낸 택배사(교환만). 넣기 전이면 null
 * @param exchangeTrackingNumber 교환 상품 송장번호(교환만). 넣기 전이면 null
 * @param attachments         첨부. 비공개로 저장한 증빙 사진은 조회할 때마다 몇 분짜리 임시 주소(url, urlExpiresAt)를 새로 만든다(#286).
 * @param adminMemo           고객에게 보이지 않는 내부 메모
 * @param shippingFee         반품이면 환불에서 뺀 반품 배송비, 교환이면 고객이 낼 교환 배송비(원)
 * @param refundAmount        반품으로 결제 수단에 돌려준 금액(원). shippingFeeRefund가 들어 있다
 * @param refundPoints        반품으로 적립금에 돌려준 금액(원)
 * @param couponDiscountShare 반품한 상품에 나눠 붙인 할인(원, 쿠폰·사업자 회원·첫 구매 할인, #283). 돌려주지 않는다
 * @param shippingFeeRefund   refundAmount에 들어 있는 처음 배송비(원). 판매자 사유로 남은 상품을 모두 반품했을 때만 0보다 크다
 * @param restock             돌려받은 상품을 재고로 되돌렸는지(반품·교환). 완료(반품은 환불 시작) 전이면 null
 * @param refundStatus        반품 환불 진행. REQUESTED(PG 결과 확인 중, 보정 작업이 마무리한다), DONE(환불 완료). 시작 전이면 null
 * @param requestedAt         신청 시각
 * @param completedAt         완료 시각. 완료 전이면 null
 * @param statusHistory       상태 이력(오래된 것부터). 상세(GET /api/v1/admin/claims/{claimId})에서만 주고 목록에서는 null
 */
public record AdminClaimResponse(Long id, Long orderId, String orderNo, Long memberId, ClaimType type,
		ClaimStatus status, String reason, String description, List<ItemResponse> items,
		ClaimReturnMethod returnMethod, ReturnAddressResponse returnAddress, String returnCourier,
		String returnTrackingNumber, String exchangeCourier, String exchangeTrackingNumber,
		List<AttachmentResponse> attachments,
		String adminMemo, long shippingFee, long refundAmount, long refundPoints, long couponDiscountShare,
		long shippingFeeRefund, Boolean restock, ClaimRefundStatus refundStatus, LocalDateTime requestedAt,
		LocalDateTime completedAt, List<StatusHistoryResponse> statusHistory) {

	/**
	 * @param temporaryUrls 비공개 증빙 사진의 임시 주소를 만드는 함수(FileStorage.temporaryUrl)
	 */
	public static AdminClaimResponse of(OrderClaim claim, List<StatusHistoryResponse> statusHistory,
			Function<String, TemporaryUrl> temporaryUrls) {
		return new AdminClaimResponse(claim.getId(), claim.getOrderId(), claim.getOrderNo(), claim.getMemberId(),
				claim.getType(), claim.getStatus(), claim.getReason(), claim.getDescription(),
				ClaimResponse.items(claim), claim.getReturnMethod(),
				ReturnAddressResponse.from(claim.getReturnAddress()), claim.getReturnCourier(),
				claim.getReturnTrackingNumber(), claim.getExchangeCourier(), claim.getExchangeTrackingNumber(),
				ClaimResponse.attachments(claim, temporaryUrls),
				claim.getAdminMemo(), claim.getShippingFee(), claim.getRefundAmount(), claim.getRefundPoints(),
				claim.getCouponDiscountShare(), claim.getShippingFeeRefund(), claim.getRestock(),
				claim.getRefundStatus(), claim.getCreatedAt(), claim.getCompletedAt(), statusHistory);
	}
}
