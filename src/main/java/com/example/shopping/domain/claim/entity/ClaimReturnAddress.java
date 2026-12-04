package com.example.shopping.domain.claim.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 반품·교환 상품을 회수할 곳(#258). 취소 신청에는 없다. */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ClaimReturnAddress {

	@Column(name = "return_recipient", length = 50)
	private String recipient;

	@Column(name = "return_recipient_phone", length = 30)
	private String recipientPhone;

	@Column(name = "return_zip_code", length = 10)
	private String zipCode;

	@Column(name = "return_address", length = 200)
	private String address;

	@Column(name = "return_address_detail", length = 200)
	private String addressDetail;

	public static ClaimReturnAddress of(String recipient, String recipientPhone, String zipCode, String address,
			String addressDetail) {
		ClaimReturnAddress returnAddress = new ClaimReturnAddress();
		returnAddress.recipient = recipient;
		returnAddress.recipientPhone = recipientPhone;
		returnAddress.zipCode = zipCode;
		returnAddress.address = address;
		returnAddress.addressDetail = addressDetail;
		return returnAddress;
	}
}
