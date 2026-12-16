package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 찜 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class WishlistApiTests {

	private static final String PASSWORD = "test-pass-1234";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Test
	void 찜_등록_해제는_여러_번_보내도_결과가_같고_최근에_찜한_상품부터_보인다() throws Exception {
		RequestPostProcessor member = member(insertMember("wish@example.com"));
		long helmet = insertProduct("안전모", "ON_SALE");
		long gloves = insertProduct("안전장갑", "SOLD_OUT");

		mockMvc.perform(put("/api/v1/me/wishlist/{id}", helmet).with(member)).andExpect(status().isOk());
		mockMvc.perform(put("/api/v1/me/wishlist/{id}", helmet).with(member)).andExpect(status().isOk());
		mockMvc.perform(put("/api/v1/me/wishlist/{id}", gloves).with(member)).andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/me/wishlist").with(member))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(2))
				.andExpect(jsonPath("$.data.content[0].product.id").value(gloves))
				// 품절 상품은 목록에 남고 soldOut으로 알린다.
				.andExpect(jsonPath("$.data.content[0].product.soldOut").value(true))
				.andExpect(jsonPath("$.data.content[0].wishedAt").isNotEmpty())
				.andExpect(jsonPath("$.data.content[1].product.id").value(helmet))
				.andExpect(jsonPath("$.data.content[1].product.name").value("안전모"));
		mockMvc.perform(get("/api/v1/me/wishlist/product-ids").with(member))
				.andExpect(jsonPath("$.data.length()").value(2))
				.andExpect(jsonPath("$.data[0]").value(gloves))
				.andExpect(jsonPath("$.data[1]").value(helmet));

		mockMvc.perform(delete("/api/v1/me/wishlist/{id}", helmet).with(member)).andExpect(status().isOk());
		mockMvc.perform(delete("/api/v1/me/wishlist/{id}", helmet).with(member)).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/me/wishlist/product-ids").with(member))
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0]").value(gloves));
	}

	@Test
	void 숨김_삭제된_상품은_찜할_수_없고_목록에서_빠진다() throws Exception {
		RequestPostProcessor member = member(insertMember("hidden@example.com"));
		long hidden = insertProduct("비공개 상품", "HIDDEN");
		long product = insertProduct("판매 중 상품", "ON_SALE");

		mockMvc.perform(put("/api/v1/me/wishlist/{id}", hidden).with(member))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
		mockMvc.perform(put("/api/v1/me/wishlist/{id}", 999_999L).with(member))
				.andExpect(status().isNotFound());

		mockMvc.perform(put("/api/v1/me/wishlist/{id}", product).with(member)).andExpect(status().isOk());
		jdbcTemplate.update("update product set status = 'DELETED' where id = ?", product);
		mockMvc.perform(get("/api/v1/me/wishlist").with(member))
				.andExpect(jsonPath("$.data.totalElements").value(0));
		mockMvc.perform(get("/api/v1/me/wishlist/product-ids").with(member))
				.andExpect(jsonPath("$.data.length()").value(0));
	}

	@Test
	void 찜은_1000개까지이고_남의_찜은_보이지_않으며_로그인해야_한다() throws Exception {
		long memberId = insertMember("many-wishes@example.com");
		RequestPostProcessor member = member(memberId);
		long product = insertProduct("천 한 번째", "ON_SALE");
		List<Object[]> rows = new ArrayList<>();
		long seed = insertProduct("채우기", "ON_SALE");
		for (int i = 0; i < 1000; i++) {
			rows.add(new Object[] { memberId, seed + 100_000 + i });
		}
		jdbcTemplate.batchUpdate("""
				insert into wishlist_item (member_id, product_id, created_at, updated_at) values (?, ?, now(), now())
				""", rows);

		mockMvc.perform(put("/api/v1/me/wishlist/{id}", product).with(member))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("WISHLIST_LIMIT_EXCEEDED"));

		RequestPostProcessor other = member(insertMember("other-wishes@example.com"));
		mockMvc.perform(put("/api/v1/me/wishlist/{id}", seed).with(other)).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/me/wishlist").with(other))
				.andExpect(jsonPath("$.data.totalElements").value(1));
		mockMvc.perform(get("/api/v1/me/wishlist")).andExpect(status().isUnauthorized());
		mockMvc.perform(put("/api/v1/me/wishlist/{id}", seed)).andExpect(status().isUnauthorized());
	}

	/** 탈퇴는 트랜잭션 없이 돈다. 삭제 쿼리의 트랜잭션 누락이 가려지지 않게 이 테스트만 커밋하고 끝나면 직접 지운다. */
	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 탈퇴하면_찜을_모두_지운다() throws Exception {
		long memberId = insertMember("leaving-wish@example.com");
		long productId = insertProduct("탈퇴 테스트 안전화", "ON_SALE");
		try {
			RequestPostProcessor member = member(memberId);
			mockMvc.perform(put("/api/v1/me/wishlist/{id}", productId).with(member)).andExpect(status().isOk());

			mockMvc.perform(delete("/api/v1/me").with(member).contentType(MediaType.APPLICATION_JSON)
							.content("{\"password\":\"" + PASSWORD + "\"}"))
					.andExpect(status().isOk());

			assertThat(jdbcTemplate.queryForObject("select count(*) from wishlist_item where member_id = ?",
					Long.class, memberId)).isZero();
		} finally {
			jdbcTemplate.update("delete from wishlist_item where member_id = ?", memberId);
			jdbcTemplate.update("delete from member where id = ?", memberId);
			jdbcTemplate.update("delete from product where id = ?", productId);
		}
	}

	private RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}

	private long insertMember(String email) {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, phone, role, status, created_at, updated_at)
				values (?, ?, '홍길동', '01012345678', 'USER', 'ACTIVE', now(), now())
				""", email, passwordEncoder.encode(PASSWORD));
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private long insertProduct(String name, String status) {
		jdbcTemplate.update("""
				insert into product (name, base_price, price_visible, status, created_at, updated_at)
				values (?, 25000, true, ?, now(), now())
				""", name, status);
		return jdbcTemplate.queryForObject("select max(id) from product where name = ?", Long.class, name);
	}
}
