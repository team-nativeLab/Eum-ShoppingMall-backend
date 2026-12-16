package com.example.shopping.domain.history.event;

import com.example.shopping.domain.history.entity.StatusHistoryTarget;

/**
 * 주문·문의·취소 신청 등의 상태가 바뀌어 이력을 남겼다. 상태를 바꾼 트랜잭션 안에서 바로 전달된다.
 *
 * @param targetType 대상 종류
 * @param targetId   대상 ID
 * @param status     바뀐 상태 이름(예: SHIPPED)
 */
public record StatusChangedEvent(StatusHistoryTarget targetType, Long targetId, String status) {
}
