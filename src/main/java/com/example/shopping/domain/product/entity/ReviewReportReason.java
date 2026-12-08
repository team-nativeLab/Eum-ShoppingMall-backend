package com.example.shopping.domain.product.entity;

/**
 * 리뷰 신고 사유(1-2). API에는 이름 그대로(SPAM 등) 주고받는다.
 * SPAM(광고·홍보), ABUSE(욕설·비방), OBSCENE(음란·선정적인 내용), PRIVACY(개인정보 노출),
 * IRRELEVANT(상품과 관련 없는 내용), OTHER(기타, detail에 적는다)
 */
public enum ReviewReportReason {
	SPAM, ABUSE, OBSCENE, PRIVACY, IRRELEVANT, OTHER
}
