package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.transaction.annotation.Transactional;

/** 장바구니 담기(3-6): 같은 옵션은 수량을 더하고, Idempotency-Key는 선택이며 보내면 재전송을 한 번만 더한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CartIdempotencyTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private long memberId;
	private long skuId;

	@BeforeEach
	void setUp() {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values ('cart-idem@example.com', 'hash', '장바구니', 'USER', 'ACTIVE', now(), now())
				""");
		memberId = jdbcTemplate.queryForObject("select id from member where email = 'cart-idem@example.com'",
				Long.class);
		jdbcTemplate.update("""
				insert into product (name, base_price, price_visible, status, created_at, updated_at)
				values ('장바구니 안전모', 18900, true, 'ON_SALE', now(), now())
				""");
		long productId = jdbcTemplate.queryForObject("select id from product where name = '장바구니 안전모'", Long.class);
		jdbcTemplate.update("insert into product_sku (product_id, option_name, price, stock, version) values (?, '화이트', 18900, 5, 0)",
				productId);
		skuId = jdbcTemplate.queryForObject("select id from product_sku where product_id = ?", Long.class, productId);
	}

	@Test
	void 키_없이_같은_옵션을_다시_담으면_수량을_더한다() throws Exception {
		add(null, 2).andExpect(status().isOk()).andExpect(header().doesNotExist("Idempotency-Replayed"));
		add(null, 1).andExpect(status().isOk());
		assertThat(cartRows()).isOne();
		assertThat(quantity()).isEqualTo(3);
	}

	@Test
	void 같은_키로_다시_보내면_한_번만_더하고_다른_본문이면_409다() throws Exception {
		add("cart-1", 2).andExpect(status().isOk()).andExpect(header().string("Idempotency-Replayed", "false"));
		add("cart-1", 2).andExpect(status().isOk()).andExpect(header().string("Idempotency-Replayed", "true"))
				.andExpect(jsonPath("$.data.items[0].quantity").value(2));
		assertThat(quantity()).isEqualTo(2);
		add("cart-1", 3).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_CONFLICT"));
		// 새 키는 새 요청이라 수량을 더한다.
		add("cart-2", 1).andExpect(header().string("Idempotency-Replayed", "false"));
		assertThat(quantity()).isEqualTo(3);
		add("bad key!", 1).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_INVALID"));
		assertThat(quantity()).isEqualTo(3);
	}

	@Test
	void 실패하면_문서화한_code를_준다() throws Exception {
		add(null, 0).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		mockMvc.perform(post("/api/v1/cart/items").with(member()).contentType(MediaType.APPLICATION_JSON)
						.content("{\"skuId\":999999,\"quantity\":1}"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
		add(null, 1_000_000_000).andExpect(status().isOk());
		add(null, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OUT_OF_STOCK"));
		mockMvc.perform(post("/api/v1/cart/items").contentType(MediaType.APPLICATION_JSON)
						.content("{\"skuId\":%d,\"quantity\":1}".formatted(skuId)))
				.andExpect(status().isUnauthorized());
	}

	private ResultActions add(String key, int quantity) throws Exception {
		var request = post("/api/v1/cart/items").with(member()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"skuId\":%d,\"quantity\":%d}".formatted(skuId, quantity));
		if (key != null) {
			request.header("Idempotency-Key", key);
		}
		return mockMvc.perform(request);
	}

	private org.springframework.test.web.servlet.request.RequestPostProcessor member() {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}

	private long cartRows() {
		return jdbcTemplate.queryForObject("select count(*) from cart_item where member_id = ?", Long.class, memberId);
	}

	private int quantity() {
		return jdbcTemplate.queryForObject("select quantity from cart_item where member_id = ? and sku_id = ?",
				Integer.class, memberId, skuId);
	}
}
