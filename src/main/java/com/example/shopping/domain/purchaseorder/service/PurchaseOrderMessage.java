package com.example.shopping.domain.purchaseorder.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow;

/**
 * 발주처에 보내는 발주서(#314). 발주에 필요한 주문번호·상품·옵션·수량만 넣고, 주문자 이름·연락처·배송지는 넣지 않는다.
 */
record PurchaseOrderMessage(String title, String text) {

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

	static PurchaseOrderMessage of(String serviceName, String supplierName, String deliveryNo, LocalDateTime now,
			List<PurchaseOrderLineRow> lines) {
		StringBuilder text = new StringBuilder()
				.append(supplierName).append(" 담당자님, 아래 상품을 발주합니다.\n\n")
				.append("발주번호: ").append(deliveryNo).append('\n')
				.append("발주 일시: ").append(now.format(TIME)).append('\n')
				.append("품목 수: ").append(lines.size()).append("건\n\n");
		int number = 1;
		for (PurchaseOrderLineRow line : lines) {
			text.append(number++).append(". ").append(line.productName()).append(" / ").append(line.optionName())
					.append(" / ").append(line.quantity()).append("개 (주문번호 ").append(line.orderNo()).append(")\n");
		}
		text.append("\n주문번호와 상품·옵션이 같은 발주를 이미 받으셨다면 한 번만 처리해 주세요.\n").append(serviceName).append('\n');
		return new PurchaseOrderMessage(
				"[" + serviceName + "] 발주서 " + deliveryNo + " (" + lines.size() + "건)", text.toString());
	}
}
