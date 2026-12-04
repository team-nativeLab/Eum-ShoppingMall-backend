package com.example.shopping.domain.order.dto.response;

import com.example.shopping.domain.order.entity.RemoteArea;

/**
 * 배송지 우편번호의 추가 배송비(#254). 주문서에서 배송지를 고르면 배송비 옆에 보여 준다.
 *
 * @param zipCode  확인한 우편번호
 * @param area     추가 배송비 지역. NONE(없음), JEJU(제주), ISLAND(도서산간)
 * @param extraFee 주문 배송비에 더해지는 추가 배송비(원). 추가 배송비를 꺼 두었거나 지역이 아니면 0
 */
public record RemoteAreaFeeResponse(String zipCode, RemoteArea area, long extraFee) {
}
