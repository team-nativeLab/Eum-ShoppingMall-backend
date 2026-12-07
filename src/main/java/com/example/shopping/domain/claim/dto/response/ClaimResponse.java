package com.example.shopping.domain.claim.dto.response;

import java.time.LocalDateTime;
import java.util.List;

import com.example.shopping.domain.claim.entity.ClaimAttachment;
import com.example.shopping.domain.claim.entity.ClaimReturnAddress;
import com.example.shopping.domain.claim.entity.ClaimReturnMethod;
import com.example.shopping.domain.claim.entity.ClaimStatus;
import com.example.shopping.domain.claim.entity.ClaimType;
import com.example.shopping.domain.claim.entity.OrderClaim;
import com.example.shopping.domain.claim.entity.OrderClaimItem;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 취소·반품·교환 신청(#258)
 *
 * @param id            신청 ID
 * @param orderNo       주문번호
 * @param type          CANCEL(취소), RETURN(반품), EXCHANGE(교환)
 * @param status        REQUESTED(접수), PROCESSING(처리 중), COMPLETED(완료), REJECTED(거절), WITHDRAWN(철회)
 * @param reason        신청 사유
 * @param description   상세 설명
 * @param items         신청한 품목
 * @param returnMethod  PICKUP(방문 회수), DIRECT(직접 발송). 취소면 null
 * @param returnAddress 회수지. 취소면 null
 * @param returnCourier          회수 택배사. 넣기 전이면 null
 * @param returnTrackingNumber   회수 송장번호. 넣기 전이면 null
 * @param exchangeCourier        교환 상품을 보낸 택배사(교환만). 보내기 전이면 null
 * @param exchangeTrackingNumber 교환 상품 송장번호(교환만). 보내기 전이면 null
	 * @param attachments   호환용 첨부 메타데이터만 반환한다. 파일 바이트와 URL은 저장·반환하지 않는다.
 * @param shippingFee   반품이면 환불에서 뺀 반품 배송비, 교환이면 고객이 낼 교환 배송비(원). 완료 전이거나 고객이 내지 않으면 0
 * @param refundAmount  반품으로 결제 수단에 돌려준 금액(원). 완료 전이면 0
 * @param refundPoints  반품으로 적립금에 돌려준 금액(원). 완료 전이면 0
 * @param requestedAt   신청 시각
 * @param completedAt   완료 시각. 완료 전이면 null
 */
public record ClaimResponse(Long id, String orderNo, ClaimType type, ClaimStatus status, String reason,
		String description, List<ItemResponse> items, ClaimReturnMethod returnMethod,
		ReturnAddressResponse returnAddress, String returnCourier, String returnTrackingNumber,
		String exchangeCourier, String exchangeTrackingNumber, List<AttachmentResponse> attachments, long shippingFee,
		long refundAmount, long refundPoints, LocalDateTime requestedAt, LocalDateTime completedAt) {

	public static ClaimResponse from(OrderClaim claim) {
		boolean completed = claim.getStatus() == ClaimStatus.COMPLETED;
		return new ClaimResponse(claim.getId(), claim.getOrderNo(), claim.getType(), claim.getStatus(),
				claim.getReason(), claim.getDescription(), items(claim), claim.getReturnMethod(),
				ReturnAddressResponse.from(claim.getReturnAddress()), claim.getReturnCourier(),
				claim.getReturnTrackingNumber(), claim.getExchangeCourier(), claim.getExchangeTrackingNumber(),
				attachments(claim),
				completed ? claim.getShippingFee() : 0, completed ? claim.getRefundAmount() : 0,
				completed ? claim.getRefundPoints() : 0, claim.getCreatedAt(), claim.getCompletedAt());
	}

	static List<ItemResponse> items(OrderClaim claim) {
		return claim.getItems().stream().map(ItemResponse::from).toList();
	}

	static List<AttachmentResponse> attachments(OrderClaim claim) {
		return claim.getAttachments().stream().map(AttachmentResponse::from).toList();
	}

	/**
	 * 신청한 품목. 이름과 단가는 주문할 때의 값이다.
	 *
	 * @param orderItemId 주문 품목 ID
	 * @param productId   상품 ID
	 * @param skuId       옵션(SKU) ID
	 * @param productName 상품명
	 * @param optionName  옵션 이름
	 * @param orderPrice  단가(원)
	 * @param quantity    신청 수량
	 * @param exchangeSkuId      교환으로 받을 다른 옵션(SKU) ID. 같은 옵션으로 교환하거나 교환이 아니면 null
	 * @param exchangeOptionName 교환으로 받을 다른 옵션의 이름. 같은 옵션으로 교환하거나 교환이 아니면 null
	 */
	@Schema(name = "ClaimItemResponse")
	public record ItemResponse(Long orderItemId, Long productId, Long skuId, String productName, String optionName,
			long orderPrice, int quantity, Long exchangeSkuId, String exchangeOptionName) {

		static ItemResponse from(OrderClaimItem item) {
			return new ItemResponse(item.getOrderItemId(), item.getProductId(), item.getSkuId(),
					item.getProductName(), item.getOptionName(), item.getOrderPrice(), item.getQuantity(),
					item.getExchangeSkuId(), item.getExchangeOptionName());
		}
	}

	/**
	 * 회수지
	 *
	 * @param recipient      이름
	 * @param recipientPhone 연락처
	 * @param zipCode        우편번호
	 * @param address        주소
	 * @param addressDetail  상세 주소. 없으면 null
	 */
	@Schema(name = "ClaimReturnAddressResponse")
	public record ReturnAddressResponse(String recipient, String recipientPhone, String zipCode, String address,
			String addressDetail) {

		static ReturnAddressResponse from(ClaimReturnAddress address) {
			if (address == null || address.getRecipient() == null) {
				return null;
			}
			return new ReturnAddressResponse(address.getRecipient(), address.getRecipientPhone(),
					address.getZipCode(), address.getAddress(), address.getAddressDetail());
		}
	}

	/**
	 * 첨부 파일 정보
	 *
	 * @param fileName  파일 이름
	 * @param mimeType  파일 형식
	 * @param sizeBytes 크기(바이트)
	 * @param fileKey   고객 이미지 업로드의 fileKey. 파일 정보만 보낸 첨부면 null
	 * @param url       올린 이미지의 공개 주소. 파일 정보만 보낸 첨부면 null
	 */
	@Schema(name = "ClaimAttachmentResponse")
	public record AttachmentResponse(String fileName, String mimeType, long sizeBytes, String fileKey, String url) {

		static AttachmentResponse from(ClaimAttachment attachment) {
			return new AttachmentResponse(attachment.getFileName(), attachment.getMimeType(),
					attachment.getSizeBytes(), attachment.getFileKey(), attachment.getUrl());
		}
	}
}
