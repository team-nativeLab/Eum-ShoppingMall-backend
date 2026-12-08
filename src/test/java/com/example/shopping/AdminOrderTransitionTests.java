package com.example.shopping;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 주문 상태 전이표(3-2)와 관리자 취소의 배송 후 거절(3-1).
 * 허용: PAID→PREPARING→SHIPPED→DELIVERED 한 단계씩. 같은 상태는 그대로 200. 나머지는 409다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AdminOrderTransitionTests {

	private static final String INVOICE = ",\"courier\":\"CJ대한통운\",\"trackingNumber\":\"1234567890\"";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private long adminId;
	private long buyerId;
	private int sequence;

	@BeforeEach
	void setUp() {
		adminId = insertMember("transition-admin@example.com", "ADMIN");
		buyerId = insertMember("transition-buyer@example.com", "USER");
	}

	@Test
	void 한_단계씩_앞으로만_바꾼다() throws Exception {
		long order = insertOrder("PAID");
		change(order, "{\"status\":\"PREPARING\"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("PREPARING"));
		// 같은 상태는 아무것도 바꾸지 않는다.
		change(order, "{\"status\":\"PREPARING\"}").andExpect(status().isOk());
		change(order, "{\"status\":\"SHIPPED\"}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVOICE_REQUIRED"));
		change(order, "{\"status\":\"SHIPPED\"" + INVOICE + "}").andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("SHIPPED"));
		change(order, "{\"status\":\"DELIVERED\"}").andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("DELIVERED"));
	}

	@Test
	void 건너뛰기와_되돌리기는_409_INVALID_ORDER_STATUS다() throws Exception {
		List<String[]> rejected = List.of(
				new String[] { "PAID", "SHIPPED" }, new String[] { "PAID", "DELIVERED" },
				new String[] { "PREPARING", "DELIVERED" }, new String[] { "SHIPPED", "PREPARING" },
				new String[] { "DELIVERED", "SHIPPED" }, new String[] { "DELIVERED", "PREPARING" },
				new String[] { "PENDING", "PREPARING" }, new String[] { "PAYMENT_PROCESSING", "PREPARING" },
				new String[] { "WAITING_DEPOSIT", "PREPARING" }, new String[] { "CANCELED", "PREPARING" },
				new String[] { "EXPIRED", "SHIPPED" },
				// 취소 처리 중인 주문을 상품 준비중으로 되돌릴 수 없다(서버 보정 흐름만 되돌린다).
				new String[] { "CANCEL_REQUESTED", "PREPARING" }, new String[] { "CANCEL_REQUESTED", "DELIVERED" },
				// 결제·취소 상태는 이 API로 지정하지 않는다.
				new String[] { "PREPARING", "PAID" }, new String[] { "PAID", "CANCELED" });
		for (String[] transition : rejected) {
			long order = insertOrder(transition[0]);
			String extra = transition[1].equals("SHIPPED") ? INVOICE : "";
			change(order, "{\"status\":\"" + transition[1] + "\"" + extra + "}")
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.code").value("INVALID_ORDER_STATUS"));
			assertStatus(order, transition[0]);
		}
		change(insertOrder("PAID"), "{\"status\":\"WHATEVER\"}").andExpect(status().isBadRequest());
	}

	@Test
	void 취소_처리_중인_주문은_배송중으로_바꿀_수_없다() throws Exception {
		long order = insertOrder("CANCEL_REQUESTED");
		change(order, "{\"status\":\"SHIPPED\"" + INVOICE + "}")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ORDER_CANCEL_CLAIM_PENDING"));
		assertStatus(order, "CANCEL_REQUESTED");
	}

	/**
	 * 관리자 취소는 PG를 부르므로 트랜잭션 밖에서 돌아 테스트 트랜잭션의 데이터를 보지 못한다.
	 * 이 테스트만 데이터를 커밋해 확인하고 끝나면 직접 지운다(거절된 취소는 아무것도 바꾸지 않는다).
	 */
	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 배송이_시작된_주문은_관리자도_취소하지_못하고_반품_교환으로_안내한다() throws Exception {
		try {
			for (String shipped : List.of("SHIPPED", "DELIVERED")) {
				long order = insertOrder(shipped);
				cancel(order).andExpect(status().isConflict())
						.andExpect(jsonPath("$.code").value("CANCEL_NOT_ALLOWED_AFTER_SHIPPING"))
						.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("반품·교환")));
				assertStatus(order, shipped);
			}
			for (String unavailable : List.of("PENDING", "CANCELED", "EXPIRED", "CANCEL_REQUESTED")) {
				long order = insertOrder(unavailable);
				cancel(order).andExpect(status().isConflict())
						.andExpect(jsonPath("$.code").value("CANCEL_NOT_ALLOWED"));
				assertStatus(order, unavailable);
			}
		} finally {
			jdbcTemplate.update("delete from orders where member_id = ?", buyerId);
			jdbcTemplate.update("delete from member where id in (?, ?)", adminId, buyerId);
		}
	}

	private ResultActions change(long orderId, String body) throws Exception {
		return mockMvc.perform(patch("/api/v1/admin/orders/{id}", orderId).with(admin())
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions cancel(long orderId) throws Exception {
		return mockMvc.perform(post("/api/v1/admin/orders/{id}/cancel", orderId).with(admin())
				.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"고객 요청\"}"));
	}

	private void assertStatus(long orderId, String expected) {
		org.assertj.core.api.Assertions.assertThat(
				jdbcTemplate.queryForObject("select status from orders where id = ?", String.class, orderId))
				.as("order %d", orderId).isEqualTo(expected);
	}

	private RequestPostProcessor admin() {
		return jwt().jwt(token -> token.subject(String.valueOf(adminId)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}

	private long insertMember(String email, String role) {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values (?, 'hash', '전이 테스트', ?, 'ACTIVE', now(), now())
				""", email, role);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private long insertOrder(String status) {
		String orderNo = "TR-" + (++sequence);
		String previous = status.equals("CANCEL_REQUESTED") ? "PAID" : null;
		jdbcTemplate.update("""
				insert into orders (order_no, member_id, status, total_amount, item_amount, discount_amount,
				                    shipping_fee, order_name, recipient, expires_at, version, cancel_previous_status,
				                    created_at, updated_at)
				values (?, ?, ?, 30000, 30000, 0, 0, '안전용품', '홍길동', now(), 0, ?, now(), now())
				""", orderNo, buyerId, status, previous);
		return jdbcTemplate.queryForObject("select id from orders where order_no = ?", Long.class, orderNo);
	}
}
