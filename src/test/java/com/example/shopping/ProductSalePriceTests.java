package com.example.shopping;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

/** 목록·상세의 가격과 가격대 필터·가격순·할인 판정은 모두 실제 판매가(판매 중인 옵션 중 가장 낮은 가격)를 쓴다(#305). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ProductSalePriceTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void 목록과_상세의_가격은_판매_중인_옵션_중_가장_낮은_가격이다() throws Exception {
		long options = insertProduct("옵션 여러 개", 1_222_222_123, null, true);
		insertSku(options, 150_000, true);
		insertSku(options, 132_123, true);
		insertSku(options, 1_000, false);
		long noOption = insertProduct("옵션 없음", 20_000, null, true);
		long hiddenPrice = insertProduct("금액 미표시", 30_000, null, false);
		insertSku(hiddenPrice, 25_000, true);

		search("sort", "newest")
				.andExpect(jsonPath("$.data.content[*].name", contains("금액 미표시", "옵션 없음", "옵션 여러 개")))
				.andExpect(jsonPath("$.data.content[0].price").value(nullValue()))
				.andExpect(jsonPath("$.data.content[1].price").value(20_000))
				.andExpect(jsonPath("$.data.content[2].price").value(132_123));
		detail(options).andExpect(jsonPath("$.data.price").value(132_123));
		detail(noOption).andExpect(jsonPath("$.data.price").value(20_000));
		detail(hiddenPrice).andExpect(jsonPath("$.data.price").value(nullValue()));
	}

	@Test
	void 가격대_필터는_실제_판매가로_거른다() throws Exception {
		insertSku(insertProduct("판매가만 범위 안", 1_222_222_123, null, true), 132_123, true);
		insertSku(insertProduct("대표가만 범위 안", 150_000, null, true), 900_000, true);
		insertProduct("옵션 없이 범위 안", 199_000, null, true);
		insertSku(insertProduct("금액 미표시", 150_000, null, false), 150_000, true);

		search("minPrice", "100000", "maxPrice", "200000", "sort", "newest")
				.andExpect(jsonPath("$.data.content[*].name", contains("옵션 없이 범위 안", "판매가만 범위 안")))
				.andExpect(jsonPath("$.data.totalElements").value(2));
		// 경계 금액도 포함한다.
		search("minPrice", "132123", "maxPrice", "132123")
				.andExpect(jsonPath("$.data.content[*].name", contains("판매가만 범위 안")));
	}

	@Test
	void 가격순은_실제_판매가로_정렬하고_금액_미표시_상품은_항상_맨_뒤다() throws Exception {
		insertSku(insertProduct("대표가만 비쌈", 900_000, null, true), 10_000, true);
		insertProduct("옵션 없음", 20_000, null, true);
		insertSku(insertProduct("대표가만 쌈", 1_000, null, true), 30_000, true);
		insertSku(insertProduct("금액 미표시", 5_000, null, false), 5_000, true);

		search("sort", "price_asc")
				.andExpect(jsonPath("$.data.content[*].name", contains("대표가만 비쌈", "옵션 없음", "대표가만 쌈", "금액 미표시")));
		search("sort", "price_desc")
				.andExpect(jsonPath("$.data.content[*].name", contains("대표가만 쌈", "옵션 없음", "대표가만 비쌈", "금액 미표시")));
	}

	@Test
	void 할인_상품은_정가가_실제_판매가보다_높은_상품이다() throws Exception {
		insertSku(insertProduct("옵션이 정가보다 쌈", 12_000, 10_000L, true), 9_000, true);
		insertSku(insertProduct("옵션이 정가보다 비쌈", 9_000, 10_000L, true), 11_000, true);
		insertSku(insertProduct("정가와 같음", 9_000, 10_000L, true), 10_000, true);

		search("collection", "discounted")
				.andExpect(jsonPath("$.data.content[*].name", contains("옵션이 정가보다 쌈")));
	}

	@Test
	@WithMockUser(roles = "ADMIN")
	void 옵션_가격을_바꾸거나_판매를_중지하면_목록_가격도_바뀐다() throws Exception {
		String created = send(post("/api/v1/admin/products"), """
				{"name":"가격 바꾸는 안전모","basePrice":50000,
				 "skus":[{"optionName":"A","price":40000,"stock":1},{"optionName":"B","price":45000,"stock":1}]}
				""").andExpect(status().isCreated())
				// 관리자 응답의 basePrice는 입력한 값 그대로다.
				.andExpect(jsonPath("$.data.basePrice").value(50_000))
				.andReturn().getResponse().getContentAsString();
		int productId = JsonPath.read(created, "$.data.id");
		int first = JsonPath.read(created, "$.data.skus[0].id");
		int second = JsonPath.read(created, "$.data.skus[1].id");
		search().andExpect(jsonPath("$.data.content[0].price").value(40_000));

		send(patch("/api/v1/admin/products/{id}/skus/{sku}", productId, second),
				"{\"optionName\":\"B\",\"price\":35000}").andExpect(status().isOk());
		search().andExpect(jsonPath("$.data.content[0].price").value(35_000));

		mockMvc.perform(delete("/api/v1/admin/products/{id}/skus/{sku}", productId, second)).andExpect(status().isOk());
		search("maxPrice", "40000").andExpect(jsonPath("$.data.content[0].price").value(40_000))
				.andExpect(jsonPath("$.data.content[0].defaultSkuId").value(first));
	}

	private ResultActions search(String... params) throws Exception {
		MockHttpServletRequestBuilder request = get("/api/v1/products");
		for (int i = 0; i < params.length; i += 2) {
			request.param(params[i], params[i + 1]);
		}
		return mockMvc.perform(request).andExpect(status().isOk());
	}

	private ResultActions detail(long productId) throws Exception {
		return mockMvc.perform(get("/api/v1/products/{id}", productId)).andExpect(status().isOk());
	}

	private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
		return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private long insertProduct(String name, long basePrice, Long listPrice, boolean priceVisible) {
		jdbcTemplate.update("""
				insert into product (name, base_price, list_price, price_visible, status, created_at, updated_at)
				values (?, ?, ?, ?, 'ON_SALE', now(), now())
				""", name, basePrice, listPrice, priceVisible);
		return jdbcTemplate.queryForObject("select max(id) from product", Long.class);
	}

	private void insertSku(long productId, long price, boolean active) {
		jdbcTemplate.update("""
				insert into product_sku (product_id, option_name, price, stock, is_active, version)
				values (?, ?, ?, 10, ?, 0)
				""", productId, "옵션 " + price, price, active);
	}
}
