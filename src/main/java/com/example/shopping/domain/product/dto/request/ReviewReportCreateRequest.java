package com.example.shopping.domain.product.dto.request;

import com.example.shopping.domain.product.entity.ReviewReportReason;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 리뷰 신고(1-2)
 *
 * @param reason 신고 사유. SPAM(광고·홍보), ABUSE(욕설·비방), OBSCENE(음란·선정적인 내용), PRIVACY(개인정보 노출),
 *               IRRELEVANT(상품과 관련 없는 내용), OTHER(기타)
 * @param detail 자세한 내용(500자 이하). 생략할 수 있다.
 */
public record ReviewReportCreateRequest(
		@NotNull(message = "신고 사유를 골라 주세요.")
		ReviewReportReason reason,

		@Size(max = 500, message = "신고 내용은 500자 이하여야 합니다.")
		String detail) {
}
