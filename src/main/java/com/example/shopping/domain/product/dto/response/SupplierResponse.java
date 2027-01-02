package com.example.shopping.domain.product.dto.response;

import java.time.LocalDateTime;

import com.example.shopping.domain.product.entity.Supplier;
import com.example.shopping.domain.product.entity.SupplierOrderChannel;

/**
 * 관리자 발주처(#208). 담당자 연락처가 들어 있어 관리자만 본다.
 *
 * @param id                발주처 ID
 * @param companyName       회사명
 * @param contactName       담당자 이름
 * @param contactPhone      담당자 연락처
 * @param contactEmail      담당자 이메일
 * @param orderChannel      주문(발주) 정보를 받는 방식. EMAIL(이메일) 또는 FAX(팩스)
 * @param orderEmail        주문 수신 방식이 EMAIL일 때만 있다. 아니면 null
 * @param orderFax          주문 수신 방식이 FAX일 때만 있다. 아니면 null
 * @param address           한 줄 주소(호환용). 한 줄 주소를 따로 저장하지 않았으면 address1과 address2를 이어 준다. 둘 다 없으면 빈 문자열
 * @param memo              관리자 메모. 없으면 빈 문자열
 * @param orderDeadlineDays 발주 수집 마감 기한(일, 1~14). 발주 관리의 수집 창 마감 계산에 쓴다.
 * @param autoOrderEnabled  수집 창이 닫히면 자동 발주 대상(auto_target)으로 표시하는지
 * @param updatedAt         마지막 수정 시각
 * @param postalCode        우편번호(숫자 5자리, #313). 나눠 저장하지 않은 기존 발주처는 null이고 address만 있다.
 * @param address1          기본 주소(#313). 없으면 null
 * @param address2          상세 주소(#313). 없으면 null
 */
public record SupplierResponse(Long id, String companyName, String contactName, String contactPhone,
		String contactEmail, SupplierOrderChannel orderChannel, String orderEmail, String orderFax, String address,
		String memo, int orderDeadlineDays, boolean autoOrderEnabled, LocalDateTime updatedAt,
		String postalCode, String address1, String address2) {

	public static SupplierResponse from(Supplier supplier) {
		return new SupplierResponse(supplier.getId(), supplier.getCompanyName(), supplier.getContactName(),
				supplier.getContactPhone(), supplier.getContactEmail(), supplier.getOrderChannel(),
				supplier.getOrderEmail(), supplier.getOrderFax(), supplier.getFullAddress(), supplier.getMemo(),
				supplier.getOrderDeadlineDays(), supplier.isAutoOrderEnabled(), supplier.getUpdatedAt(),
				supplier.getPostalCode(), supplier.getAddress1(), supplier.getAddress2());
	}
}
