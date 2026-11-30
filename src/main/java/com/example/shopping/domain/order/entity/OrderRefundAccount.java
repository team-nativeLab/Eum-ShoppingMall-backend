package com.example.shopping.domain.order.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 가상계좌 환불 계좌(#241). 취소 결과를 알 수 없어 다시 요청할 때 같은 계좌를 보내려고, 취소가 끝날 때까지만 보관하고 끝나면 지운다.
 * 계좌번호와 예금주는 주문 ID에 묶어 암호화한다(RefundAccountStore).
 */
@Entity
@Table(name = "order_refund_account")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderRefundAccount {

	@Id
	private Long orderId;

	@Column(nullable = false, length = 10)
	private String bankCode;

	@Column(nullable = false, length = 512)
	private String accountNumberCipher;

	@Column(nullable = false, length = 512)
	private String holderNameCipher;

	@Column(nullable = false)
	private LocalDateTime createdAt;

	public static OrderRefundAccount of(Long orderId, String bankCode, String accountNumberCipher,
			String holderNameCipher, LocalDateTime createdAt) {
		OrderRefundAccount account = new OrderRefundAccount();
		account.orderId = orderId;
		account.bankCode = bankCode;
		account.accountNumberCipher = accountNumberCipher;
		account.holderNameCipher = holderNameCipher;
		account.createdAt = createdAt;
		return account;
	}
}
