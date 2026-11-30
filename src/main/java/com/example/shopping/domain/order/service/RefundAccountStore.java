package com.example.shopping.domain.order.service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.example.shopping.domain.order.entity.OrderRefundAccount;
import com.example.shopping.domain.order.repository.OrderRefundAccountRepository;
import com.example.shopping.domain.payment.gateway.RefundAccount;
import com.example.shopping.global.security.SecretCipher;
import com.example.shopping.global.security.SecretHashes;

import lombok.extern.slf4j.Slf4j;

/**
 * 가상계좌 환불 계좌 보관(#241). 취소 결과를 알 수 없어 취소 보정 작업이 같은 요청을 다시 보낼 때만 쓰고, 취소가 끝나거나
 * 되돌려지면 지운다. 계좌번호·예금주는 주문 ID에 묶어 AES-256-GCM으로 암호화해 다른 주문의 값으로 바꿔치기하지 못한다.
 */
@Slf4j
@Component
public class RefundAccountStore {

	private final OrderRefundAccountRepository repository;
	private final SecretCipher cipher;

	public RefundAccountStore(OrderRefundAccountRepository repository, SecretHashes secretHashes) {
		this.repository = repository;
		this.cipher = secretHashes.cipherFor(SecretHashes.REFUND_ACCOUNT_ENCRYPTION);
	}

	public void save(Long orderId, RefundAccount account) {
		String boundTo = boundTo(orderId);
		repository.save(OrderRefundAccount.of(orderId, account.bankCode(),
				cipher.encrypt(account.accountNumber().getBytes(StandardCharsets.UTF_8), boundTo),
				cipher.encrypt(account.holderName().getBytes(StandardCharsets.UTF_8), boundTo), LocalDateTime.now()));
	}

	/** 저장한 환불 계좌. 없거나 풀 수 없으면(JWT_SECRET을 바꾼 경우) 비어 있고, 취소 보정 작업이 담당자 알림을 보낸다. */
	public Optional<RefundAccount> find(Long orderId) {
		String boundTo = boundTo(orderId);
		return repository.findById(orderId).flatMap(stored -> {
			try {
				return Optional.of(new RefundAccount(stored.getBankCode(),
						new String(cipher.decrypt(stored.getAccountNumberCipher(), boundTo), StandardCharsets.UTF_8),
						new String(cipher.decrypt(stored.getHolderNameCipher(), boundTo), StandardCharsets.UTF_8)));
			} catch (IllegalStateException e) {
				log.warn("주문 ID {}의 환불 계좌를 풀 수 없습니다: {}", orderId, e.getMessage());
				return Optional.empty();
			}
		});
	}

	public void delete(Long orderId) {
		repository.deleteById(orderId);
	}

	private static String boundTo(Long orderId) {
		return "order-refund-account:" + orderId;
	}
}
