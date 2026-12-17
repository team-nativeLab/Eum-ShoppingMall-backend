package com.example.shopping;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.stream.Collectors;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** 상품 여러 개의 상세를 한 번에 조회(#300). 비회원 장바구니 복원에서 상품 수만큼 상세를 부르지 않게 한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ProductDetailsBatchTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void 보이는_상품만_요청한_순서대로_한_번씩_상세를_준다() throws Exception {
		long helmet = insertProduct("일괄조회 안전모", "ON_SALE");
		long gloves = insertProduct("일괄조회 장갑", "SOLD_OUT");
		long hidden = insertProduct("일괄조회 숨김", "HIDDEN");
		insertSku(helmet);

		mockMvc.perform(get("/api/v1/products/details")
						.param("ids", gloves + "," + helmet + "," + hidden + ",999999," + gloves))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data", hasSize(2)))
				.andExpect(jsonPath("$.data[0].id").value(gloves))
				.andExpect(jsonPath("$.data[1].id").value(helmet))
				.andExpect(jsonPath("$.data[1].name").value("일괄조회 안전모"))
				.andExpect(jsonPath("$.data[1].skus", hasSize(1)));
	}

	@Test
	void ID가_없거나_50개를_넘거나_숫자가_아니면_400이다() throws Exception {
		String fiftyOne = LongStream.rangeClosed(1, 51).mapToObj(Long::toString).collect(Collectors.joining(","));

		for (String ids : new String[] { fiftyOne, "", "abc" }) {
			mockMvc.perform(get("/api/v1/products/details").param("ids", ids))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		}
		mockMvc.perform(get("/api/v1/products/details"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	private long insertProduct(String name, String status) {
		jdbcTemplate.update("""
				insert into product (name, base_price, price_visible, status, created_at, updated_at)
				values (?, 30000, true, ?, now(), now())
				""", name, status);
		return jdbcTemplate.queryForObject("select id from product where name = ?", Long.class, name);
	}

	private void insertSku(long productId) {
		jdbcTemplate.update("""
				insert into product_sku (product_id, option_name, price, stock, version) values (?, '기본', 30000, 10, 0)
				""", productId);
	}
}
