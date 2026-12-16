package com.example.shopping.domain.notification.dto.request;

import jakarta.validation.constraints.NotNull;

/**
 * 앱 푸시 수신 설정 변경. 네 항목을 모두 보낸다.
 *
 * @param orderShipping 주문·배송(발송, 배송 완료)
 * @param claim         취소·반품·교환 처리 결과
 * @param inquiryAnswer 1:1 문의 답변
 * @param marketingPush 광고성 푸시. 켜려면 먼저 마케팅 정보 수신에 동의해야 한다(PUT /api/v1/me/marketing-consent)
 */
public record NotificationSettingRequest(@NotNull Boolean orderShipping, @NotNull Boolean claim,
		@NotNull Boolean inquiryAnswer, @NotNull Boolean marketingPush) {
}
