package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.product.repository.ProductReviewRepository;
import com.jayway.jsonpath.JsonPath;

/** 고객 이미지 업로드(1-3)와 사진 리뷰(1-4) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CustomerUploadApiTests {

	private static final byte[] PNG = com.example.shopping.support.TestImages.png();
	private static final byte[] JPEG = com.example.shopping.support.TestImages.jpeg();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ProductReviewRepository productReviewRepository;

	@Autowired
	private jakarta.persistence.EntityManager entityManager;

	private long buyerId;
	private long otherId;

	@BeforeEach
	void setUp() {
		buyerId = insertMember("upload-buyer@example.com", "구매자");
		otherId = insertMember("upload-other@example.com", "남");
	}

	@Test
	void 고객_토큰으로_이미지를_올리고_fileKey와_주소를_받는다() throws Exception {
		upload(buyerId, new MockMultipartFile("file", "photo.png", "image/png", PNG))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.fileKey").isString())
				.andExpect(jsonPath("$.data.purpose").value("REVIEW"))
				.andExpect(jsonPath("$.data.url").value(org.hamcrest.Matchers.startsWith("/files/")))
				.andExpect(jsonPath("$.data.urlExpiresAt").doesNotExist());
		// 파일명·형식을 바꿔도 내용으로 판별한다.
		upload(buyerId, new MockMultipartFile("file", "photo.txt", "text/plain", JPEG)).andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForObject("select count(*) from customer_upload where member_id = ?", Long.class,
				buyerId)).isEqualTo(2);
		assertThat(jdbcTemplate.queryForList("select content_type from customer_upload where member_id = ? order by id",
				String.class, buyerId)).containsExactly("image/png", "image/jpeg");
	}

	@Test
	void 신청_증빙_사진은_비공개로_저장하고_서명한_임시_주소로만_내려받는다() throws Exception {
		String body = mockMvc.perform(multipart("/api/v1/me/uploads")
						.file(new MockMultipartFile("file", "damage.png", "image/png", PNG))
						.param("purpose", "CLAIM").with(member(buyerId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.purpose").value("CLAIM"))
				.andExpect(jsonPath("$.data.url").value(matchesPattern(
						"/files/private/[0-9a-f-]{36}\\.png\\?expires=\\d+&signature=[0-9a-f]{64}")))
				.andExpect(jsonPath("$.data.urlExpiresAt").isString())
				.andReturn().getResponse().getContentAsString();
		String fileKey = JsonPath.read(body, "$.data.fileKey");
		String url = JsonPath.read(body, "$.data.url");
		Map<String, Object> saved = jdbcTemplate.queryForMap(
				"select url, storage_key, purpose from customer_upload where file_key = ?", fileKey);
		assertThat(saved.get("url")).isNull();
		assertThat(saved.get("storage_key")).isEqualTo(url.substring("/files/".length(), url.indexOf('?')));
		assertThat(saved.get("purpose")).isEqualTo("CLAIM");

		// 임시 주소로는 로그인 없이 받을 수 있고, 브라우저·중간 서버에 남기지 않는다.
		mockMvc.perform(get(url).with(anonymous()))
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", containsString("no-store")))
				.andExpect(content().bytes(PNG));
		// 서명이 없거나 바뀐 주소, 공개 파일 경로로는 받을 수 없다.
		String path = url.substring(0, url.indexOf('?'));
		mockMvc.perform(get(path).with(anonymous())).andExpect(status().isNotFound());
		mockMvc.perform(get(url.replaceAll("signature=[0-9a-f]{64}", "signature=" + "0".repeat(64)))
				.with(anonymous())).andExpect(status().isNotFound());
		mockMvc.perform(get(url.replaceAll("expires=\\d+", "expires=99999999999")).with(anonymous()))
				.andExpect(status().isNotFound());
		mockMvc.perform(get("/files/" + path.substring("/files/private/".length())).with(anonymous()))
				.andExpect(status().isNotFound());

		// 신청 증빙으로 올린 사진은 리뷰에 붙일 수 없다(공개되면 안 된다).
		long productId = insertProduct("증빙 사진 안전모");
		long item = insertDeliveredItem(productId, buyerId, "화이트");
		writeReview(productId, buyerId, item, List.of(fileKey))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("UPLOAD_FILE_KEY_INVALID"));
		// 없는 용도는 400
		mockMvc.perform(multipart("/api/v1/me/uploads").file(new MockMultipartFile("file", "p.png", "image/png", PNG))
						.param("purpose", "BANNER").with(member(buyerId)))
				.andExpect(status().isBadRequest());
	}

	@Test
	void 이미지가_아니거나_5MB를_넘으면_거절하고_로그인이_필요하다() throws Exception {
		upload(buyerId, new MockMultipartFile("file", "photo.png", "image/png", "not an image".getBytes()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_FILE"));
		byte[] large = Arrays.copyOf(PNG, 5 * 1024 * 1024 + 1);
		upload(buyerId, new MockMultipartFile("file", "large.png", "image/png", large))
				.andExpect(status().isContentTooLarge())
				.andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
		mockMvc.perform(multipart("/api/v1/me/uploads").file(new MockMultipartFile("file", "p.png", "image/png", PNG))
						.with(anonymous()))
				.andExpect(status().isUnauthorized());
		assertThat(jdbcTemplate.queryForObject("select count(*) from customer_upload", Long.class)).isZero();
	}

	@Test
	void 관리자_업로드_경로는_여전히_관리자_전용이다() throws Exception {
		MockMultipartFile file = new MockMultipartFile("file", "p.png", "image/png", PNG);
		mockMvc.perform(multipart("/api/v1/uploads").file(file).with(member(buyerId))).andExpect(status().isForbidden());
		mockMvc.perform(post("/api/v1/uploads/presigned-url").with(member(buyerId))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"contentType\":\"image/png\",\"contentLength\":100}"))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/v1/uploads/complete").with(member(buyerId))
						.contentType(MediaType.APPLICATION_JSON).content("{\"fileKey\":\"x\"}"))
				.andExpect(status().isForbidden());
	}

	@Test
	void 사진_리뷰를_쓰면_images가_오고_photoOnly로_사진_리뷰만_본다() throws Exception {
		long productId = insertProduct("사진 리뷰 안전모");
		long photoItem = insertDeliveredItem(productId, buyerId, "화이트");
		long plainItem = insertDeliveredItem(productId, otherId, "블랙");
		String first = fileKey(buyerId, PNG);
		String second = fileKey(buyerId, JPEG);
		String firstUrl = urlOf(first);

		String body = writeReview(productId, buyerId, photoItem, List.of(first, second))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.images.length()").value(2))
				.andExpect(jsonPath("$.data.images[0].url").value(firstUrl))
				.andExpect(jsonPath("$.data.images[1].url").value(urlOf(second)))
				.andReturn().getResponse().getContentAsString();
		long photoReview = ((Number) JsonPath.read(body, "$.data.id")).longValue();
		writeReview(productId, otherId, plainItem, null)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.images.length()").value(0));

		mockMvc.perform(get("/api/v1/products/{id}/reviews", productId))
				.andExpect(jsonPath("$.data.totalElements").value(2));
		mockMvc.perform(get("/api/v1/products/{id}/reviews", productId).param("photoOnly", "true"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].id").value(photoReview))
				.andExpect(jsonPath("$.data.content[0].images[0].url").value(firstUrl));
		mockMvc.perform(get("/api/v1/products/{id}/reviews/summary", productId))
				.andExpect(jsonPath("$.data.totalCount").value(2))
				.andExpect(jsonPath("$.data.photoReviewCount").value(1));
		// 관리자 리뷰 목록에도 사진이 보이고, 참조 없는 이미지 정리는 리뷰 사진을 지우지 않는다.
		long adminId = insertAdmin();
		mockMvc.perform(get("/api/v1/admin/reviews").param("productId", String.valueOf(productId))
						.with(jwt().jwt(t -> t.subject(String.valueOf(adminId)))
								.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
				.andExpect(jsonPath("$.data.content[?(@.id == %d)].images[0].url".formatted(photoReview))
						.value(firstUrl));
		assertThat(productReviewRepository.findAllImageUrls()).contains(firstUrl, urlOf(second));
		assertThat(jdbcTemplate.queryForList("select used_for from customer_upload where file_key in (?, ?)",
				String.class, first, second)).containsOnly("REVIEW");

		// 사진 리뷰를 지우면 사진 연결도 함께 지워진다(리뷰를 가리키는 외래 키가 삭제를 막지 않는다).
		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
						.delete("/api/v1/products/{productId}/reviews/{reviewId}", productId, photoReview)
						.with(member(buyerId)))
				.andExpect(status().isOk());
		entityManager.flush();
		assertThat(jdbcTemplate.queryForObject("select count(*) from product_review_image where review_id = ?",
				Long.class, photoReview)).isZero();
		mockMvc.perform(get("/api/v1/products/{id}/reviews/summary", productId))
				.andExpect(jsonPath("$.data.photoReviewCount").value(0));
	}

	@Test
	void 남의_업로드_이미_쓴_업로드_오래된_업로드_겹친_키_6장은_붙일_수_없다() throws Exception {
		long productId = insertProduct("사진 검증 안전화");
		long item = insertDeliveredItem(productId, buyerId, "260");
		String mine = fileKey(buyerId, PNG);
		String others = fileKey(otherId, PNG);
		String old = fileKey(buyerId, PNG);
		jdbcTemplate.update("update customer_upload set created_at = ? where file_key = ?",
				LocalDateTime.now().minusDays(2), old);
		// 테스트 트랜잭션 하나에서 업로드를 저장했으므로, 바꾼 시각을 다시 읽게 영속성 컨텍스트를 비운다.
		entityManager.clear();

		for (List<String> keys : List.of(List.of(others), List.of(old), List.of(mine, mine),
				List.of("00000000-0000-0000-0000-000000000000"))) {
			writeReview(productId, buyerId, item, keys)
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("UPLOAD_FILE_KEY_INVALID"));
		}
		List<String> six = List.of(mine, fileKey(buyerId, PNG), fileKey(buyerId, PNG), fileKey(buyerId, PNG),
				fileKey(buyerId, PNG), fileKey(buyerId, PNG));
		writeReview(productId, buyerId, item, six).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		// 실패한 요청은 업로드를 쓰지 않았다. 같은 키로 다시 쓸 수 있다.
		writeReview(productId, buyerId, item, List.of(mine)).andExpect(status().isCreated());
		long otherItem = insertDeliveredItem(productId, buyerId, "265");
		writeReview(productId, buyerId, otherItem, List.of(mine))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("UPLOAD_FILE_KEY_INVALID"));
	}

	private String fileKey(long memberId, byte[] content) throws Exception {
		String body = upload(memberId, new MockMultipartFile("file", "p.img", "application/octet-stream", content))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.data.fileKey");
	}

	private String urlOf(String fileKey) {
		return jdbcTemplate.queryForObject("select url from customer_upload where file_key = ?", String.class, fileKey);
	}

	private ResultActions upload(long memberId, MockMultipartFile file) throws Exception {
		return mockMvc.perform(multipart("/api/v1/me/uploads").file(file).with(member(memberId)));
	}

	private ResultActions writeReview(long productId, long memberId, long orderItemId, List<String> imageKeys)
			throws Exception {
		String keys = imageKeys == null ? "null"
				: imageKeys.stream().map(key -> "\"" + key + "\"").reduce((a, b) -> a + "," + b)
						.map(joined -> "[" + joined + "]").orElse("[]");
		return mockMvc.perform(post("/api/v1/products/{id}/reviews", productId).with(member(memberId))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"orderItemId\":%d,\"rating\":5,\"content\":\"사진 리뷰입니다\",\"imageKeys\":%s}"
						.formatted(orderItemId, keys)));
	}

	private RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}

	private long insertMember(String email, String name) {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values (?, 'hash', ?, 'USER', 'ACTIVE', now(), now())
				""", email, name);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private long insertAdmin() {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, role, status, created_at, updated_at)
				values ('photo-admin@example.com', 'hash', '관리자', 'ADMIN', 'ACTIVE', now(), now())
				""");
		return jdbcTemplate.queryForObject("select id from member where email = 'photo-admin@example.com'", Long.class);
	}

	private long insertProduct(String name) {
		jdbcTemplate.update("""
				insert into product (name, base_price, price_visible, status, created_at, updated_at)
				values (?, 30000, true, 'ON_SALE', now(), now())
				""", name);
		return jdbcTemplate.queryForObject("select id from product where name = ?", Long.class, name);
	}

	private long insertDeliveredItem(long productId, long memberId, String option) {
		jdbcTemplate.update("insert into product_sku (product_id, option_name, price, stock, version) values (?, ?, 30000, 10, 0)",
				productId, option);
		long skuId = jdbcTemplate.queryForObject("select id from product_sku where product_id = ? and option_name = ?",
				Long.class, productId, option);
		String orderNo = "UP-" + productId + "-" + option;
		jdbcTemplate.update("""
				insert into orders (order_no, member_id, status, total_amount, item_amount, discount_amount,
				                    shipping_fee, order_name, recipient, expires_at, version, created_at, updated_at)
				values (?, ?, 'DELIVERED', 30000, 30000, 0, 0, '안전용품', '홍길동', now(), 0, now(), now())
				""", orderNo, memberId);
		long orderId = jdbcTemplate.queryForObject("select id from orders where order_no = ?", Long.class, orderNo);
		jdbcTemplate.update("""
				insert into order_item (order_id, sku_id, product_name, option_name, order_price, quantity, status)
				values (?, ?, '사진 리뷰 상품', ?, 30000, 1, 'ORDERED')
				""", orderId, skuId, option);
		return jdbcTemplate.queryForObject("select id from order_item where order_id = ?", Long.class, orderId);
	}
}
