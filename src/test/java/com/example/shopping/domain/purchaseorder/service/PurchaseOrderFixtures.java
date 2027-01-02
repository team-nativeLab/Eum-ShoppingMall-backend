package com.example.shopping.domain.purchaseorder.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import com.example.shopping.domain.purchaseorder.sender.FaxSender;
import com.example.shopping.global.mail.EmailSender;

/** 발주 전송 테스트가 함께 쓰는 데이터와 메일·팩스 대역(#314) */
final class PurchaseOrderFixtures {

	private final JdbcTemplate jdbcTemplate;
	private final long buyerId;

	PurchaseOrderFixtures(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values ('po-send-buyer@example.com', 'hash', '주문자이름', 'USER', 'ACTIVE', now(), now())
				""");
		this.buyerId = jdbcTemplate.queryForObject("select id from member where email = 'po-send-buyer@example.com'",
				Long.class);
	}

	/** @param address 이메일이나 팩스 번호. null이면 받을 곳이 없는 발주처 */
	long supplier(String name, int deadlineDays, String channel, String address) {
		jdbcTemplate.update("""
				insert into supplier (company_name, contact_name, contact_phone, contact_email, order_channel, order_email,
				                      order_fax, address, memo, order_deadline_days, auto_order_enabled, created_at, updated_at)
				values (?, '담당자', '02-0000-0000', 'contact@example.com', ?, ?, ?, '', '', ?, true, now(), now())
				""", name, channel, "EMAIL".equals(channel) ? address : null, "FAX".equals(channel) ? address : null,
				deadlineDays);
		return jdbcTemplate.queryForObject("select id from supplier where company_name = ?", Long.class, name);
	}

	/** 상품 하나와 옵션 하나. 옵션 ID를 돌려준다. */
	long sku(String productName, Long supplierId) {
		jdbcTemplate.update("""
				insert into product (name, base_price, price_visible, status, supplier_id, created_at, updated_at)
				values (?, 10000, true, 'ON_SALE', ?, now(), now())
				""", productName, supplierId);
		long productId = jdbcTemplate.queryForObject("select id from product where name = ?", Long.class, productName);
		jdbcTemplate.update("insert into product_sku (product_id, option_name, price, stock, version) values (?, 'L', 10000, 10, 0)",
				productId);
		return jdbcTemplate.queryForObject("select id from product_sku where product_id = ?", Long.class, productId);
	}

	/** 품목이 하나인 주문 */
	long order(String orderNo, String status, LocalDateTime orderedAt, long skuId) {
		jdbcTemplate.update("""
				insert into orders (order_no, member_id, status, total_amount, item_amount, discount_amount,
				                    shipping_fee, order_name, recipient, expires_at, version, created_at, updated_at)
				values (?, ?, ?, 10000, 10000, 0, 0, '안전용품', '받는사람', now(), 0, ?, ?)
				""", orderNo, buyerId, status, orderedAt, orderedAt);
		long orderId = jdbcTemplate.queryForObject("select id from orders where order_no = ?", Long.class, orderNo);
		item(orderId, skuId, "ORDERED");
		return orderId;
	}

	void item(long orderId, long skuId, String status) {
		jdbcTemplate.update("""
				insert into order_item (order_id, sku_id, product_name, option_name, order_price, quantity, status)
				select ?, s.id, p.name, s.option_name, 10000, 2, ? from product_sku s join product p on p.id = s.product_id
				where s.id = ?
				""", orderId, status, skuId);
	}

	LocalDateTime sentAt(long orderId) {
		return jdbcTemplate.queryForObject("select min(purchase_sent_at) from order_item where order_id = ?",
				LocalDateTime.class, orderId);
	}

	/** "상태:이유:횟수". 보내려 한 적이 없으면 null */
	String delivery(long orderId) {
		List<String> rows = jdbcTemplate.query("""
				select d.status, d.failure_reason, d.attempt_count from purchase_order_delivery d
				join order_item i on i.id = d.order_item_id where i.order_id = ? order by i.id
				""", (rs, n) -> rs.getString(1) + ":" + rs.getString(2) + ":" + rs.getInt(3), orderId);
		return rows.isEmpty() ? null : rows.get(0);
	}

	/** 보낸 발주서를 남기고, 정한 대로 실패하는 메일·팩스 대역 */
	abstract static class RecordingSender {

		record Sent(String to, String title, String text) {
		}

		final List<Sent> sent = new CopyOnWriteArrayList<>();
		volatile boolean configured;
		volatile RuntimeException failure;
		/** 보내는 동안 일어날 일 */
		volatile Runnable whileSending;

		RecordingSender() {
			reset();
		}

		void reset() {
			sent.clear();
			configured = true;
			failure = null;
			whileSending = () -> {
			};
		}

		public boolean isConfigured() {
			return configured;
		}

		public void send(String to, String title, String text) {
			whileSending.run();
			if (failure != null) {
				throw failure;
			}
			sent.add(new Sent(to, title, text));
		}
	}

	static final class RecordingEmail extends RecordingSender implements EmailSender {
	}

	static final class RecordingFax extends RecordingSender implements FaxSender {
	}

	@TestConfiguration
	static class Senders {

		@Bean
		@Primary
		RecordingEmail recordingPurchaseEmailSender() {
			return new RecordingEmail();
		}

		@Bean
		@Primary
		RecordingFax recordingPurchaseFaxSender() {
			return new RecordingFax();
		}
	}
}
