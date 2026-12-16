package com.example.shopping.domain.notification.listener;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.example.shopping.domain.claim.entity.ClaimType;
import com.example.shopping.domain.claim.entity.OrderClaim;
import com.example.shopping.domain.claim.repository.OrderClaimRepository;
import com.example.shopping.domain.history.event.StatusChangedEvent;
import com.example.shopping.domain.notification.entity.MemberNotificationType;
import com.example.shopping.domain.notification.service.MemberNotificationService;
import com.example.shopping.domain.order.entity.Order;
import com.example.shopping.domain.order.repository.OrderRepository;
import com.example.shopping.domain.support.repository.InquiryRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 상태가 바뀌면 회원 알림함에 남긴다(수신 설정이 켜져 있으면 앱 푸시도 보낸다).
 * <ul>
 * <li>주문: 발송(SHIPPED), 배송 완료(DELIVERED)</li>
 * <li>취소·반품·교환: 완료(COMPLETED), 거절(REJECTED)</li>
 * <li>1:1 문의: 답변(ANSWERED). 비회원 문의는 알림함이 없어 남기지 않는다.</li>
 * </ul>
 * 고객이 쓴 문의 제목·내용은 알림에 넣지 않는다(잠금 화면에 보일 수 있다). 알림을 남기지 못해도 원래 작업은 계속한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CustomerNotificationListener {

	private final MemberNotificationService memberNotificationService;
	private final OrderRepository orderRepository;
	private final OrderClaimRepository orderClaimRepository;
	private final InquiryRepository inquiryRepository;

	@EventListener
	public void onStatusChanged(StatusChangedEvent event) {
		try {
			switch (event.targetType()) {
				case ORDER -> onOrder(event.targetId(), event.status());
				case CLAIM -> onClaim(event.targetId(), event.status());
				case INQUIRY -> onInquiry(event.targetId(), event.status());
				default -> {
				}
			}
		} catch (RuntimeException e) {
			log.warn("회원 알림을 남기지 못했습니다: {} {} {}", event.targetType(), event.targetId(), event.status(), e);
		}
	}

	private void onOrder(Long orderId, String status) {
		if (!"SHIPPED".equals(status) && !"DELIVERED".equals(status)) {
			return;
		}
		Order order = orderRepository.findById(orderId).orElse(null);
		if (order == null || order.getMemberId() == null) {
			return;
		}
		String link = "/mypage/orders/" + order.getOrderNo();
		if ("SHIPPED".equals(status)) {
			memberNotificationService.notify(order.getMemberId(), MemberNotificationType.ORDER_SHIPPED,
					"상품이 발송되었습니다", "주문 " + order.getOrderNo() + " 상품을 보냈습니다. 주문 상세에서 송장번호를 확인하세요.", link);
		} else {
			memberNotificationService.notify(order.getMemberId(), MemberNotificationType.ORDER_DELIVERED,
					"배송이 완료되었습니다", "주문 " + order.getOrderNo() + " 상품이 도착했습니다.", link);
		}
	}

	private void onClaim(Long claimId, String status) {
		if (!"COMPLETED".equals(status) && !"REJECTED".equals(status)) {
			return;
		}
		OrderClaim claim = orderClaimRepository.findById(claimId).orElse(null);
		if (claim == null || claim.getMemberId() == null) {
			return;
		}
		String label = label(claim.getType());
		String link = "/mypage/claims/" + claimId;
		if ("COMPLETED".equals(status)) {
			memberNotificationService.notify(claim.getMemberId(), MemberNotificationType.CLAIM_COMPLETED,
					label + (claim.getType() == ClaimType.CANCEL ? "가" : "이") + " 완료되었습니다", "주문 " + claim.getOrderNo() + "의 " + label + " 신청을 처리했습니다.", link);
		} else {
			memberNotificationService.notify(claim.getMemberId(), MemberNotificationType.CLAIM_REJECTED,
					label + " 신청이 거절되었습니다", "주문 " + claim.getOrderNo() + "의 " + label + " 신청이 거절되었습니다. 신청 내역에서 사유를 확인하세요.",
					link);
		}
	}

	private void onInquiry(Long inquiryId, String status) {
		if (!"ANSWERED".equals(status)) {
			return;
		}
		inquiryRepository.findById(inquiryId)
				.filter(inquiry -> inquiry.getMemberId() != null)
				.ifPresent(inquiry -> memberNotificationService.notify(inquiry.getMemberId(),
						MemberNotificationType.INQUIRY_ANSWERED, "문의에 답변이 등록되었습니다",
						"남기신 1:1 문의에 답변이 등록되었습니다.", "/mypage/inquiries/" + inquiryId));
	}

	private static String label(ClaimType type) {
		return switch (type) {
			case CANCEL -> "취소";
			case RETURN -> "반품";
			case EXCHANGE -> "교환";
		};
	}
}
