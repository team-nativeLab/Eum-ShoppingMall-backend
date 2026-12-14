package com.example.shopping;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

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
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

/**
 * 상품별 배송비(#283): 관리자 상품 등록·수정의 배송비 방식과 장바구니·주문서 배송비 계산.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ProductShippingFeeTests {

	private static final long ADMIN_ID = 900L;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private long buyer;

	@BeforeEach
	void setUp() throws Exception {
		buyer = insertMember();
		mockMvc.perform(put("/api/v1/admin/shipping-policy").with(admin()).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"shippingFee":3000,"freeShippingThreshold":50000,"remoteAreaFeeEnabled":true,
								 "jejuExtraFee":5000,"islandExtraFee":7000}
								"""))
				.andExpect(status().isOk());
	}

	@Test
	void 상품별_배송비는_방식에_맞는_금액이_있어야_하고_방식을_바꾸면_쓰지_않는_금액을_지운다() throws Exception {
		createProduct("""
				{"name":"고정 배송비 누락","basePrice":10000,"status":"HIDDEN","shippingFeeType":"FIXED"}
				""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PRODUCT_SHIPPING_FEE_INVALID"));
		createProduct("""
				{"name":"무료 기준 누락","basePrice":10000,"status":"HIDDEN","shippingFeeType":"CONDITIONAL_FREE",
				 "shippingFee":3000}
				""")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PRODUCT_SHIPPING_FEE_INVALID"));
		createProduct("""
				{"name":"배송비 상한","basePrice":10000,"status":"HIDDEN","shippingFeeType":"FIXED",
				 "shippingFee":1000001}
				""")
				.andExpect(status().isBadRequest());

		// 방식을 보내지 않으면 쇼핑몰 기본 정책을 따른다. 기본 방식에서는 배송비 금액을 저장하지 않는다.
		long defaultProduct = idOf(createProduct("""
				{"name":"기본 배송","basePrice":10000,"status":"HIDDEN","shippingFee":2000}
				""")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.shippingFeeType").value("DEFAULT"))
				.andExpect(jsonPath("$.data.shippingFee").doesNotExist())
				.andExpect(jsonPath("$.data.freeShippingThreshold").doesNotExist()));

		long productId = idOf(createProduct("""
				{"name":"조건부 무료","basePrice":10000,"shippingFeeType":"CONDITIONAL_FREE","shippingFee":3000,
				 "freeShippingThreshold":30000,"skus":[{"optionName":"기본","price":10000,"stock":5}]}
				""")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.shippingFeeType").value("CONDITIONAL_FREE"))
				.andExpect(jsonPath("$.data.shippingFee").value(3000))
				.andExpect(jsonPath("$.data.freeShippingThreshold").value(30000)));

		// 고정 배송비로 바꾸면 배송비는 그대로 두고 무료 기준을 지운다.
		updateProduct(productId, "{\"shippingFeeType\":\"FIXED\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.shippingFeeType").value("FIXED"))
				.andExpect(jsonPath("$.data.shippingFee").value(3000))
				.andExpect(jsonPath("$.data.freeShippingThreshold").doesNotExist());
		updateProduct(productId, "{\"shippingFee\":4000}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.shippingFeeType").value("FIXED"))
				.andExpect(jsonPath("$.data.shippingFee").value(4000));
		// 조건부 무료로 바꾸면서 기준을 보내지 않으면 거절하고 저장된 값은 그대로다.
		updateProduct(productId, "{\"shippingFeeType\":\"CONDITIONAL_FREE\"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PRODUCT_SHIPPING_FEE_INVALID"));
		mockMvc.perform(get("/api/v1/products/{productId}", productId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.shippingFeeType").value("FIXED"))
				.andExpect(jsonPath("$.data.shippingFee").value(4000))
				.andExpect(jsonPath("$.data.freeShippingThreshold").doesNotExist());

		updateProduct(productId, "{\"shippingFeeType\":\"FREE\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.shippingFee").doesNotExist());
		mockMvc.perform(get("/api/v1/admin/products/{productId}", defaultProduct).with(admin()))
				.andExpect(jsonPath("$.data.shippingFeeType").value("DEFAULT"));
	}

	@Test
	void 기본_정책_상품은_금액을_합쳐_무료배송을_정하고_상품별_배송비는_상품마다_한_번_받으며_추가_배송비는_주문마다_한_번이다()
			throws Exception {
		long[] helmet = createProductWithSkus("안전모", "{}", 20000);
		long[] gloves = createProductWithSkus("장갑", "{}", 20000);
		// 같은 상품의 두 옵션은 고정 배송비를 한 번만 낸다.
		long[] boots = createProductWithSkus("안전화",
				"{\"shippingFeeType\":\"FIXED\",\"shippingFee\":2500}", 10000, 10000);
		long[] vest = createProductWithSkus("조끼",
				"{\"shippingFeeType\":\"CONDITIONAL_FREE\",\"shippingFee\":4000,\"freeShippingThreshold\":30000}", 15000);
		long[] mask = createProductWithSkus("마스크", "{\"shippingFeeType\":\"FREE\"}", 5000);

		// 기본 정책 상품 40,000원(무료배송 기준 50,000원 미만) 3,000원 + 고정 2,500원 + 조건부 무료 30,000원(기준 이상) 0원
		// + 무료 0원 + 제주 추가 배송비 5,000원(주문마다 한 번)
		preview("63100", line(helmet[0], 1), line(gloves[0], 1), line(boots[0], 1), line(boots[1], 1),
				line(vest[0], 2), line(mask[0], 1))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.itemAmount").value(95000))
				.andExpect(jsonPath("$.data.shippingFee").value(3000 + 2500 + 5000))
				.andExpect(jsonPath("$.data.remoteAreaFee").value(5000))
				.andExpect(jsonPath("$.data.totalAmount").value(95000 + 10500));

		// 기본 정책 상품만 60,000원이면 무료배송이고, 조건부 무료 상품은 15,000원이라 4,000원을 받는다.
		preview("06236", line(helmet[0], 3), line(vest[0], 1))
				.andExpect(jsonPath("$.data.shippingFee").value(4000))
				.andExpect(jsonPath("$.data.remoteAreaFee").value(0));

		// 장바구니 예상 배송비도 같은 계산이다(배송지를 고르기 전이라 추가 배송비는 없다).
		addToCart(helmet[0], 1);
		addToCart(boots[0], 1);
		addToCart(boots[1], 2);
		mockMvc.perform(get("/api/v1/cart").with(member(buyer)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.itemAmount").value(50000))
				.andExpect(jsonPath("$.data.shippingFee").value(3000 + 2500))
				.andExpect(jsonPath("$.data.paymentAmount").value(55500));

		// 주문도 미리 계산한 금액 그대로 만든다.
		String body = mockMvc.perform(post("/api/v1/orders").with(member(buyer))
						.contentType(MediaType.APPLICATION_JSON).content("""
								{"items":[{"skuId":%d,"quantity":3},{"skuId":%d,"quantity":1}],
								 "delivery":{"recipient":"홍길동","recipientPhone":"010-1234-5678","zipCode":"63100",
								             "address":"제주시 1","addressDetail":"101호","deliveryRequest":"문 앞"}}
								""".formatted(helmet[0], vest[0])))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.amount").value(75000 + 4000 + 5000))
				.andReturn().getResponse().getContentAsString();
		String orderNo = JsonPath.read(body, "$.data.orderNo");
		mockMvc.perform(get("/api/v1/orders/{orderNo}", orderNo).with(member(buyer)))
				.andExpect(jsonPath("$.data.shippingFee").value(9000));
	}

	private ResultActions createProduct(String json) throws Exception {
		return mockMvc.perform(post("/api/v1/admin/products").with(admin()).contentType(MediaType.APPLICATION_JSON)
				.content(json));
	}

	private ResultActions updateProduct(long productId, String json) throws Exception {
		return mockMvc.perform(patch("/api/v1/admin/products/{productId}", productId).with(admin())
				.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	/** 옵션 가격마다 옵션을 하나씩 만든 상품. 옵션 ID들을 돌려준다. */
	private long[] createProductWithSkus(String name, String shippingJson, long... prices) throws Exception {
		StringBuilder skus = new StringBuilder();
		for (int i = 0; i < prices.length; i++) {
			skus.append(i == 0 ? "" : ",").append("{\"optionName\":\"옵션%d\",\"price\":%d,\"stock\":100}"
					.formatted(i, prices[i]));
		}
		String shipping = shippingJson.substring(1, shippingJson.length() - 1);
		String json = "{\"name\":\"%s\",\"basePrice\":%d,\"skus\":[%s]%s}"
				.formatted(name, prices[0], skus, shipping.isEmpty() ? "" : "," + shipping);
		String body = createProduct(json).andExpect(status().isCreated()).andReturn().getResponse()
				.getContentAsString();
		List<Number> ids = JsonPath.read(body, "$.data.skus[*].id");
		return ids.stream().mapToLong(Number::longValue).toArray();
	}

	private static String line(long skuId, int quantity) {
		return "{\"skuId\":%d,\"quantity\":%d}".formatted(skuId, quantity);
	}

	private ResultActions preview(String zipCode, String... lines) throws Exception {
		return mockMvc.perform(post("/api/v1/orders/preview").with(member(buyer))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"items\":[%s],\"zipCode\":\"%s\"}".formatted(String.join(",", lines), zipCode)));
	}

	private void addToCart(long skuId, int quantity) throws Exception {
		mockMvc.perform(post("/api/v1/cart/items").with(member(buyer)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"skuId\":%d,\"quantity\":%d}".formatted(skuId, quantity)))
				.andExpect(status().is2xxSuccessful());
	}

	private static long idOf(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.data.id"))
				.longValue();
	}

	private RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}

	private RequestPostProcessor admin() {
		return jwt().jwt(token -> token.subject(String.valueOf(ADMIN_ID)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}

	private long insertMember() {
		String email = UUID.randomUUID() + "@example.com";
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values (?, 'not-used', '구매자', 'USER', 'ACTIVE', now(), now())
				""", email);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}
}
