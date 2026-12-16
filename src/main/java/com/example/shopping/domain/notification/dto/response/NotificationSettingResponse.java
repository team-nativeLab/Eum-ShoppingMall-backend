package com.example.shopping.domain.notification.dto.response;

/**
 * 앱 푸시 수신 설정. 알림함에는 설정과 관계없이 늘 남는다.
 *
 * @param orderShipping 주문·배송(발송, 배송 완료)
 * @param claim         취소·반품·교환 처리 결과
 * @param inquiryAnswer 1:1 문의 답변
 * @param marketingPush 광고성 푸시. 마케팅 정보 수신에 동의하지 않았으면 늘 false
 */
public record NotificationSettingResponse(boolean orderShipping, boolean claim, boolean inquiryAnswer,
		boolean marketingPush) {
}
