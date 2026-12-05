package com.example.shopping.domain.benefit.dto.response;

import com.example.shopping.global.response.PageResponse;

/**
 * 내 적립금(#256)
 *
 * @param balance 지금 쓸 수 있는 적립금(원)
 * @param history 증감 내역. 최근 것부터
 */
public record MyPointsResponse(long balance, PageResponse<PointHistoryResponse> history) {
}
