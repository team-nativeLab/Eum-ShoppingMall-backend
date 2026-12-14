package com.example.shopping.domain.claim.dto.request;

import java.util.List;

import com.example.shopping.domain.claim.entity.ClaimReturnAddress;
import com.example.shopping.domain.claim.entity.ClaimReturnMethod;
import com.example.shopping.domain.claim.entity.ClaimType;
import com.example.shopping.domain.claim.entity.OrderClaim;
import com.example.shopping.domain.order.dto.request.RefundAccountRequest;
import com.example.shopping.domain.product.entity.ProductSku;
import com.example.shopping.global.validation.ContactFormats;
import com.example.shopping.global.validation.ValidationPatterns;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 취소·반품·교환 신청(#258). 주문마다 처리 중인(REQUESTED·PROCESSING) 신청은 하나다.
 * 취소는 배송 전(PENDING·WAITING_DEPOSIT·PAID·PREPARING) 주문 전체를 취소한다. items를 보내지 않으면 주문 상품 전체이고,
 * 보내면 모든 품목을 주문 수량 그대로 넣어야 한다(일부 취소는 없다).
 * 반품·교환은 배송중·배송완료(SHIPPED·DELIVERED) 주문에서 items·returnMethod·returnAddress를 보낸다.
 *
 * @param type          CANCEL(취소), RETURN(반품), EXCHANGE(교환)
 * @param reason        신청 사유(100자 이하). 예: 단순 변심, 상품 불량, 오배송
 * @param description   상세 설명(1,000자 이하)
 * @param items         신청할 주문 품목과 수량(50개 이하). 주문 상세 items의 id를 orderItemId로 보낸다. 같은 품목을 두 번 보내면
 *                      수량을 더한다. 반품·교환은 주문 수량에서 이미 반품한 수량(returnedQuantity)을 뺀 만큼까지다.
 *                      교환은 품목마다 받을 옵션(exchangeSkuId)을 고를 수 있다.
 * @param returnMethod  반품·교환 상품을 보내는 방법. PICKUP(방문 회수), DIRECT(직접 발송). 반품·교환에 필수, 취소는 보내지 않는다.
 * @param returnAddress 회수지(방문 회수할 곳, 직접 발송이면 보내는 사람). 반품·교환에 필수, 취소는 보내지 않는다.
	 * @param attachments   첨부 파일(최대 5개). 사진은 고객 이미지 업로드(POST /api/v1/me/uploads?purpose=CLAIM)로 먼저 올리고 받은 fileKey를 넣는다.
	 *                      fileKey 없이 파일 정보(이름·형식·크기)만 보내는 예전 방식도 그대로 받는다(이 경우 이미지는 저장되지 않는다).
 * @param refundAccount 환불받을 계좌. 가상계좌로 입금까지 끝난 주문(주문 상세 refundAccountRequired가 true)의 반품과 결제 뒤
 *                      취소에 필수다. 다른 결제 수단이나 교환이면 보내지 않는다.
 */
public record ClaimCreateRequest(
		@NotNull(message = "신청 유형을 골라 주세요.")
		ClaimType type,

		@NotBlank(message = "신청 사유를 입력해 주세요.")
		@Size(max = 100, message = "신청 사유는 100자 이하여야 합니다.")
		String reason,

		@NotBlank(message = "상세 설명을 입력해 주세요.")
		@Size(max = 1000, message = "상세 설명은 1,000자 이하여야 합니다.")
		String description,

		@Size(max = 50, message = "한 번에 50개 품목까지 신청할 수 있습니다.")
		List<@NotNull(message = "신청할 상품을 확인해 주세요.") @Valid Item> items,

		ClaimReturnMethod returnMethod,

		@Valid
		ReturnAddress returnAddress,

		@Size(max = OrderClaim.MAX_ATTACHMENTS, message = "첨부 파일은 5개까지 붙일 수 있습니다.")
		List<@NotNull(message = "첨부 파일 정보를 확인해 주세요.") @Valid Attachment> attachments,

		@Valid
		RefundAccountRequest refundAccount) {

	/**
	 * 신청할 주문 품목
	 *
	 * @param orderItemId   주문 품목 ID(주문 상세 items의 id)
	 * @param quantity      수량(1 이상)
	 * @param exchangeSkuId 교환으로 받을 옵션(SKU) ID. 교환만 보내고, 보내지 않으면 같은 옵션으로 교환한다. 같은 상품의 판매 중인
	 *                      옵션 중 가격이 같은 옵션만 고를 수 있다(아니면 400 CLAIM_EXCHANGE_OPTION_INVALID, 재고가 모자라면
	 *                      409 CLAIM_EXCHANGE_OUT_OF_STOCK). 옵션 목록은 상품 상세 skus에 있다.
	 */
	@Schema(name = "ClaimItemRequest")
	public record Item(
			@NotNull(message = "신청할 상품을 골라 주세요.")
			Long orderItemId,

			@NotNull(message = "수량을 입력해 주세요.")
			@Positive(message = "수량은 1개 이상이어야 합니다.")
			@Max(value = ProductSku.MAX_STOCK, message = "신청 수량이 주문 수량보다 많습니다.")
			Integer quantity,

			Long exchangeSkuId) {
	}

	/**
	 * 회수지
	 *
	 * @param recipient      이름(50자 이하)
	 * @param recipientPhone 연락처(예: 010-1234-5678)
	 * @param zipCode        우편번호(숫자 5자리)
	 * @param address        주소(200자 이하)
	 * @param addressDetail  상세 주소(200자 이하). 없으면 null
	 */
	@Schema(name = "ClaimReturnAddressRequest")
	public record ReturnAddress(
			@NotBlank(message = "회수지 이름을 입력해 주세요.")
			@Size(max = 50, message = "이름은 50자 이하여야 합니다.")
			String recipient,

			@NotBlank(message = "회수지 연락처를 입력해 주세요.")
			@Pattern(regexp = ValidationPatterns.PHONE, message = "연락처 형식이 올바르지 않습니다.")
			String recipientPhone,

			@NotBlank(message = "우편번호를 입력해 주세요.")
			@Pattern(regexp = "^\\d{5}$", message = "우편번호는 숫자 5자리여야 합니다.")
			String zipCode,

			@NotBlank(message = "회수지 주소를 입력해 주세요.")
			@Size(max = 200, message = "주소는 200자 이하여야 합니다.")
			String address,

			@Size(max = 200, message = "상세 주소는 200자 이하여야 합니다.")
			String addressDetail) {

		public ClaimReturnAddress toAddress() {
			return ClaimReturnAddress.of(recipient.strip(), ContactFormats.phone(recipientPhone), zipCode,
					address.strip(), addressDetail == null || addressDetail.isBlank() ? null : addressDetail.strip());
		}
	}

	/**
	 * 첨부 파일. fileKey를 보내면 그 업로드 이미지를 신청에 붙이고(내가 purpose=CLAIM으로 올렸고 아직 쓰지 않은 이미지만,
	 * 아니면 400 UPLOAD_FILE_KEY_INVALID), 신청 상세 attachments[].url(몇 분짜리 임시 주소, #286)로 볼 수 있다.
	 * fileKey 없이 보내면 예전처럼 파일 정보만 저장한다.
	 *
	 * @param fileName  파일 이름(255자 이하)
	 * @param mimeType  파일 형식(예: image/jpeg, 100자 이하)
	 * @param sizeBytes 크기(바이트, 0 이상 6,000,000 이하)
	 * @param fileKey   고객 이미지 업로드(POST /api/v1/me/uploads?purpose=CLAIM)가 돌려준 fileKey. 없으면 파일 정보만 저장한다.
	 */
	@Schema(name = "ClaimAttachmentRequest")
	public record Attachment(
			@NotBlank(message = "첨부 파일 이름을 확인해 주세요.")
			@Size(max = 255, message = "첨부 파일 이름은 255자 이하여야 합니다.")
			String fileName,

			@NotBlank(message = "첨부 파일 형식을 확인해 주세요.")
			@Size(max = 100, message = "첨부 파일 형식은 100자 이하여야 합니다.")
			String mimeType,

			@NotNull(message = "첨부 파일 크기를 확인해 주세요.")
			@PositiveOrZero(message = "첨부 파일 크기를 확인해 주세요.")
			@Max(value = OrderClaim.MAX_ATTACHMENT_BYTES, message = "첨부 파일은 하나에 6MB까지 붙일 수 있습니다.")
			Long sizeBytes,

			@Size(max = 36, message = "첨부 파일 키를 확인해 주세요.")
			String fileKey) {
	}
}
