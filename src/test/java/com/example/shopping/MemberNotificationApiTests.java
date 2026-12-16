package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 알림함, 앱 푸시 기기 등록, 수신 설정 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class MemberNotificationApiTests {

	private static final String PASSWORD = "test-pass-1234";
	private static final String INVOICE = ",\"courier\":\"CJ대한통운\",\"trackingNumber\":\"1234567890\"";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PasswordEncoder passwordEncoder;

	private long adminId;

	@BeforeEach
	void setUp() {
		adminId = insertMember("notification-admin@example.com", "ADMIN");
	}

	@Test
	void 주문을_발송하고_배송_완료하면_알림함에_남고_읽음_처리한다() throws Exception {
		long buyerId = insertMember("notified-buyer@example.com", "USER");
		RequestPostProcessor buyer = member(buyerId);
		long orderId = insertOrder(buyerId, "NT-1", "PREPARING");

		changeOrder(orderId, "{\"status\":\"SHIPPED\"" + INVOICE + "}").andExpect(status().isOk());
		changeOrder(orderId, "{\"status\":\"DELIVERED\"}").andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/me/notifications").with(buyer))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(2))
				.andExpect(jsonPath("$.data.content[0].type").value("ORDER_DELIVERED"))
				.andExpect(jsonPath("$.data.content[0].linkPath").value("/mypage/orders/NT-1"))
				.andExpect(jsonPath("$.data.content[0].read").value(false))
				.andExpect(jsonPath("$.data.content[1].type").value("ORDER_SHIPPED"))
				.andExpect(jsonPath("$.data.content[1].title").value("상품이 발송되었습니다"))
				.andExpect(jsonPath("$.data.content[1].body").value(org.hamcrest.Matchers.containsString("NT-1")));
		mockMvc.perform(get("/api/v1/me/notifications/unread-count").with(buyer))
				.andExpect(jsonPath("$.data.count").value(2));

		long latest = jdbcTemplate.queryForObject(
				"select max(id) from member_notification where member_id = ?", Long.class, buyerId);
		// 남의 알림은 없는 알림과 똑같이 404다.
		RequestPostProcessor other = member(insertMember("other-reader@example.com", "USER"));
		mockMvc.perform(patch("/api/v1/me/notifications/{id}/read", latest).with(other))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
		mockMvc.perform(get("/api/v1/me/notifications").with(other))
				.andExpect(jsonPath("$.data.totalElements").value(0));

		mockMvc.perform(patch("/api/v1/me/notifications/{id}/read", latest).with(buyer)).andExpect(status().isOk());
		mockMvc.perform(patch("/api/v1/me/notifications/{id}/read", latest).with(buyer)).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/me/notifications/unread-count").with(buyer))
				.andExpect(jsonPath("$.data.count").value(1));
		mockMvc.perform(patch("/api/v1/me/notifications/read-all").with(buyer)).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/me/notifications/unread-count").with(buyer))
				.andExpect(jsonPath("$.data.count").value(0));
		mockMvc.perform(get("/api/v1/me/notifications")).andExpect(status().isUnauthorized());
	}

	@Test
	void 회원_문의에_처음_답변하면_알림을_남기고_비회원_문의와_답변_수정은_남기지_않는다() throws Exception {
		long buyerId = insertMember("inquiry-buyer@example.com", "USER");
		long memberInquiry = insertInquiry(buyerId);
		long guestInquiry = insertInquiry(null);

		answer(memberInquiry, "교환해 드리겠습니다.").andExpect(status().isOk());
		answer(memberInquiry, "교환해 드리겠습니다. 회수는 내일입니다.").andExpect(status().isOk());
		answer(guestInquiry, "확인했습니다.").andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/me/notifications").with(member(buyerId)))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].type").value("INQUIRY_ANSWERED"))
				.andExpect(jsonPath("$.data.content[0].linkPath").value("/mypage/inquiries/" + memberInquiry))
				// 고객이 쓴 문의 제목은 넣지 않는다.
				.andExpect(jsonPath("$.data.content[0].body").value("남기신 1:1 문의에 답변이 등록되었습니다."));
		assertThat(jdbcTemplate.queryForObject("select count(*) from member_notification where link_path = ?",
				Long.class, "/mypage/inquiries/" + guestInquiry)).isZero();
	}

	@Test
	void 수신_설정은_기본값이_있고_광고성_푸시는_마케팅_동의가_있어야_켠다() throws Exception {
		long memberId = insertMember("settings@example.com", "USER");
		RequestPostProcessor member = member(memberId);

		mockMvc.perform(get("/api/v1/me/notification-settings").with(member))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orderShipping").value(true))
				.andExpect(jsonPath("$.data.claim").value(true))
				.andExpect(jsonPath("$.data.inquiryAnswer").value(true))
				.andExpect(jsonPath("$.data.marketingPush").value(false));

		putJson(member, "/api/v1/me/notification-settings", settings(false, true, true, true))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MARKETING_CONSENT_REQUIRED"));
		putJson(member, "/api/v1/me/notification-settings", "{\"orderShipping\":false}")
				.andExpect(status().isBadRequest());

		putJson(member, "/api/v1/me/marketing-consent", "{\"agreed\":true}").andExpect(status().isOk());
		putJson(member, "/api/v1/me/notification-settings", settings(false, true, true, true))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.orderShipping").value(false))
				.andExpect(jsonPath("$.data.marketingPush").value(true));

		// 마케팅 동의를 철회하면 설정값과 관계없이 광고성 푸시는 꺼진 것으로 보인다.
		putJson(member, "/api/v1/me/marketing-consent", "{\"agreed\":false}").andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/me/notification-settings").with(member))
				.andExpect(jsonPath("$.data.orderShipping").value(false))
				.andExpect(jsonPath("$.data.marketingPush").value(false));
	}

	@Test
	void 기기는_기기_식별자로_덮어쓰고_다른_계정으로_로그인하면_옮기며_해제한다() throws Exception {
		long first = insertMember("device-first@example.com", "USER");
		long second = insertMember("device-second@example.com", "USER");

		putJson(member(first), "/api/v1/me/push-tokens", token("device-1", "ANDROID", "token-a"))
				.andExpect(status().isOk());
		putJson(member(first), "/api/v1/me/push-tokens", token("device-1", "ANDROID", "token-b"))
				.andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForObject("select token from push_token where device_id = 'device-1'",
				String.class)).isEqualTo("token-b");

		// 같은 기기로 다른 계정에 로그인했다.
		putJson(member(second), "/api/v1/me/push-tokens", token("device-1", "ANDROID", "token-b"))
				.andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForObject("select member_id from push_token where device_id = 'device-1'",
				Long.class)).isEqualTo(second);
		// 앱을 다시 설치해 기기 식별자가 바뀌었으면 같은 토큰의 예전 줄을 지운다.
		putJson(member(second), "/api/v1/me/push-tokens", token("device-2", "IOS", "token-b"))
				.andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForList("select device_id from push_token", String.class))
				.containsExactly("device-2");

		// 남의 기기는 해제되지 않는다.
		mockMvc.perform(delete("/api/v1/me/push-tokens/{deviceId}", "device-2").with(member(first)))
				.andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForObject("select count(*) from push_token", Long.class)).isEqualTo(1);
		mockMvc.perform(delete("/api/v1/me/push-tokens/{deviceId}", "device-2").with(member(second)))
				.andExpect(status().isOk());
		assertThat(jdbcTemplate.queryForObject("select count(*) from push_token", Long.class)).isZero();

		putJson(member(first), "/api/v1/me/push-tokens", token("bad id!", "ANDROID", "token-c"))
				.andExpect(status().isBadRequest());
		putJson(member(first), "/api/v1/me/push-tokens", token("device-3", "WINDOWS", "token-c"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void 기기는_회원당_10개까지_두고_넘으면_가장_오래_등록하지_않은_기기를_지운다() throws Exception {
		long memberId = insertMember("many-devices@example.com", "USER");
		for (int i = 1; i <= 10; i++) {
			jdbcTemplate.update("""
					insert into push_token (member_id, device_id, platform, token, last_registered_at, created_at, updated_at)
					values (?, ?, 'ANDROID', ?, dateadd('DAY', ?, now()), now(), now())
					""", memberId, "old-" + i, "old-token-" + i, -100 + i);
		}
		putJson(member(memberId), "/api/v1/me/push-tokens", token("new-device", "IOS", "new-token"))
				.andExpect(status().isOk());

		assertThat(jdbcTemplate.queryForList("select device_id from push_token where member_id = ? order by device_id",
				String.class, memberId)).hasSize(10).contains("new-device").doesNotContain("old-1");
	}

	/**
	 * 탈퇴는 트랜잭션 없이 돈다. 테스트 트랜잭션으로 감싸면 삭제 쿼리의 트랜잭션 누락이 가려지므로 이 테스트만 커밋하고 끝나면 직접 지운다.
	 */
	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void 탈퇴하면_알림_기기_설정을_모두_지운다() throws Exception {
		long memberId = insertMember("leaving-notification@example.com", "USER");
		try {
			RequestPostProcessor member = member(memberId);
			jdbcTemplate.update("""
					insert into member_notification (member_id, type, title, body, created_at, updated_at)
					values (?, 'ORDER_SHIPPED', '상품이 발송되었습니다', '내용', now(), now())
					""", memberId);
			putJson(member, "/api/v1/me/push-tokens", token("leaving-device", "ANDROID", "leaving-token"))
					.andExpect(status().isOk());
			putJson(member, "/api/v1/me/notification-settings", settings(false, false, false, false))
					.andExpect(status().isOk());

			mockMvc.perform(delete("/api/v1/me").with(member).contentType(MediaType.APPLICATION_JSON)
							.content("{\"password\":\"" + PASSWORD + "\"}"))
					.andExpect(status().isOk());

			for (String table : new String[] { "member_notification", "push_token", "notification_setting" }) {
				assertThat(jdbcTemplate.queryForObject("select count(*) from " + table + " where member_id = ?",
						Long.class, memberId)).as(table).isZero();
			}
		} finally {
			for (String table : new String[] { "member_notification", "push_token", "notification_setting" }) {
				jdbcTemplate.update("delete from " + table + " where member_id = ?", memberId);
			}
			jdbcTemplate.update("delete from member where id in (?, ?)", memberId, adminId);
		}
	}

	private ResultActions changeOrder(long orderId, String body) throws Exception {
		return mockMvc.perform(patch("/api/v1/admin/orders/{id}", orderId).with(admin())
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions answer(long inquiryId, String answer) throws Exception {
		return mockMvc.perform(patch("/api/v1/admin/inquiries/{id}", inquiryId).with(admin())
				.contentType(MediaType.APPLICATION_JSON).content("{\"answer\":\"" + answer + "\"}"));
	}

	private ResultActions putJson(RequestPostProcessor member, String path, String body) throws Exception {
		return mockMvc.perform(put(path).with(member).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static String settings(boolean orderShipping, boolean claim, boolean inquiryAnswer, boolean marketing) {
		return "{\"orderShipping\":%s,\"claim\":%s,\"inquiryAnswer\":%s,\"marketingPush\":%s}"
				.formatted(orderShipping, claim, inquiryAnswer, marketing);
	}

	private static String token(String deviceId, String platform, String token) {
		return "{\"deviceId\":\"%s\",\"platform\":\"%s\",\"token\":\"%s\"}".formatted(deviceId, platform, token);
	}

	private RequestPostProcessor admin() {
		return jwt().jwt(token -> token.subject(String.valueOf(adminId)))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
	}

	private RequestPostProcessor member(long memberId) {
		return jwt().jwt(token -> token.subject(String.valueOf(memberId)))
				.authorities(new SimpleGrantedAuthority("ROLE_USER"));
	}

	private long insertMember(String email, String role) {
		jdbcTemplate.update("""
				insert into member (email, password_hash, name, phone, role, status, created_at, updated_at)
				values (?, ?, '홍길동', '01012345678', ?, 'ACTIVE', now(), now())
				""", email, passwordEncoder.encode(PASSWORD), role);
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private long insertOrder(long memberId, String orderNo, String status) {
		jdbcTemplate.update("""
				insert into orders (order_no, member_id, status, total_amount, item_amount, discount_amount,
				                    shipping_fee, order_name, recipient, expires_at, version, created_at, updated_at)
				values (?, ?, ?, 30000, 30000, 0, 0, '안전용품', '홍길동', now(), 0, now(), now())
				""", orderNo, memberId, status);
		return jdbcTemplate.queryForObject("select id from orders where order_no = ?", Long.class, orderNo);
	}

	private long insertInquiry(Long memberId) {
		jdbcTemplate.update("""
				insert into inquiry (member_id, contact_email, inquiry_type, title, content, status, created_at, updated_at)
				values (?, 'guest@example.com', '교환', '알림 테스트 문의', '내용', 'RECEIVED', now(), now())
				""", memberId);
		return jdbcTemplate.queryForObject("select max(id) from inquiry", Long.class);
	}
}
