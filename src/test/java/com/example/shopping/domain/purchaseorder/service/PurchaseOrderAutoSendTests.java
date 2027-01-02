package com.example.shopping.domain.purchaseorder.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRepository;
import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow;
import com.example.shopping.domain.purchaseorder.service.PurchaseOrderDeliveryStore.Mode;
import com.example.shopping.domain.purchaseorder.service.PurchaseOrderDispatcher.Summary;
import com.example.shopping.global.mail.EmailSender.EmailSendException;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

/** 마감된 발주의 자동 전송과 재전송(#314) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(roles = "ADMIN")
@Import(PurchaseOrderFixtures.Senders.class)
class PurchaseOrderAutoSendTests {

	private static final LocalDateTime NOW = LocalDateTime.now();
	private static final LocalDateTime THREE_DAYS_AGO = NOW.minusDays(3);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private PurchaseOrderDispatcher dispatcher;

	@Autowired
	private PurchaseOrderLineRepository lineRepository;

	@Autowired
	private PurchaseOrderFixtures.RecordingEmail email;

	@Autowired
	private PurchaseOrderFixtures.RecordingFax fax;

	private PurchaseOrderFixtures data;
	private long supplierId;
	private long skuId;

	@BeforeEach
	void setUp() {
		email.reset();
		fax.reset();
		data = new PurchaseOrderFixtures(jdbcTemplate);
		supplierId = data.supplier("세이프산업", 2, "EMAIL", "order@safe.example");
		skuId = data.sku("안전모", supplierId);
	}

	@Test
	void 마감이_지난_발주처의_라인을_한_장으로_보내고_보낸_라인만_기록한다() {
		long first = data.order("AS-1", "PAID", THREE_DAYS_AGO, skuId);
		data.item(first, skuId, "CANCELED");
		long second = data.order("AS-2", "PREPARING", NOW.minusHours(1), skuId);
		long cancelRequested = data.order("AS-3", "CANCEL_REQUESTED", THREE_DAYS_AGO, skuId);
		long canceled = data.order("AS-4", "CANCELED", THREE_DAYS_AGO, skuId);
		long shipped = data.order("AS-5", "SHIPPED", THREE_DAYS_AGO, skuId);
		long unassigned = data.order("AS-6", "PAID", THREE_DAYS_AGO, data.sku("발주처 없는 상품", null));
		long notDue = data.order("AS-7", "PAID", THREE_DAYS_AGO,
				data.sku("기한이 긴 상품", data.supplier("느린발주처", 14, "EMAIL", "slow@example.com")));
		long byFax = data.order("AS-8", "PAID", THREE_DAYS_AGO,
				data.sku("팩스 상품", data.supplier("팩스발주처", 2, "FAX", "02-9999-9999")));

		assertThat(sendDue(NOW)).isEqualTo(new Summary(3, 0));

		assertThat(email.sent).singleElement().satisfies(mail -> {
			assertThat(mail.to()).isEqualTo("order@safe.example");
			assertThat(mail.title()).contains("발주서 PO-").endsWith("(2건)");
			assertThat(mail.text()).contains("세이프산업", "1. 안전모 / L / 2개 (주문번호 AS-1)",
					"2. 안전모 / L / 2개 (주문번호 AS-2)").doesNotContain("AS-3", "AS-4", "AS-5", "AS-6", "AS-7")
					// 주문자와 받는 사람의 정보는 넣지 않는다.
					.doesNotContain("주문자이름", "받는사람");
		});
		assertThat(fax.sent).singleElement().satisfies(sent -> assertThat(sent.to()).isEqualTo("02-9999-9999"));
		for (long orderId : new long[] { second, byFax }) {
			assertThat(data.sentAt(orderId)).isNotNull();
			assertThat(data.delivery(orderId)).isEqualTo("SENT:null:1");
		}
		assertThat(jdbcTemplate.queryForList("select purchase_sent_at is not null from order_item where order_id = ? order by id",
				Boolean.class, first)).containsExactly(true, false);
		for (long orderId : new long[] { cancelRequested, canceled, shipped, unassigned, notDue }) {
			assertThat(data.sentAt(orderId)).isNull();
			assertThat(data.delivery(orderId)).isNull();
		}

		// 다시 실행해도 보낸 라인은 다시 가지 않는다.
		assertThat(sendDue(NOW.plusDays(12))).isEqualTo(new Summary(1, 0));
		assertThat(email.sent).hasSize(2).last().satisfies(mail -> assertThat(mail.to()).isEqualTo("slow@example.com"));
	}

	@Test
	void 고른_뒤_보내기_직전에_취소되거나_발주처가_바뀐_라인은_뺀다() {
		long kept = data.order("RC-1", "PAID", THREE_DAYS_AGO, skuId);
		long canceled = data.order("RC-2", "PAID", THREE_DAYS_AGO, skuId);
		long moved = data.order("RC-3", "PAID", THREE_DAYS_AGO, data.sku("옮긴 상품", supplierId));
		List<PurchaseOrderLineRow> picked = lineRepository.findWaitingLines();
		jdbcTemplate.update("update orders set status = 'CANCEL_REQUESTED' where id = ?", canceled);
		jdbcTemplate.update("update product set supplier_id = ? where name = '옮긴 상품'",
				data.supplier("다른발주처", 2, "EMAIL", "other@example.com"));

		dispatcher.send(supplierId, picked, Mode.AUTO);

		assertThat(email.sent).singleElement().satisfies(mail -> assertThat(mail.text()).contains("RC-1")
				.doesNotContain("RC-2", "RC-3"));
		entityManager.flush();
		assertThat(data.sentAt(kept)).isNotNull();
		assertThat(data.delivery(canceled)).isNull();
		assertThat(data.delivery(moved)).isNull();
	}

	@Test
	void 거절되면_이유와_횟수를_남기고_10분_간격으로_세_번까지만_다시_보낸다() throws Exception {
		long orderId = data.order("RJ-1", "PAID", THREE_DAYS_AGO, skuId);
		email.failure = new EmailSendException("550", null, true);

		assertThat(sendDue(NOW)).isEqualTo(new Summary(0, 1));
		assertThat(data.sentAt(orderId)).isNull();
		assertThat(data.delivery(orderId)).isEqualTo("FAILED:SEND_REJECTED:1");
		assertThat(line("RJ-1")).containsEntry("purchaseStage", "waiting").containsEntry("sentAt", null)
				.containsEntry("deliveryStatus", "failed").containsEntry("failureReason", "SEND_REJECTED")
				.containsEntry("attemptCount", 1);
		assertThat(line("RJ-1").get("lastAttemptedAt").toString()).endsWith("+09:00");

		assertThat(sendDue(NOW.plusMinutes(5))).isEqualTo(new Summary(0, 0));
		sendDue(NOW.plusMinutes(20));
		sendDue(NOW.plusMinutes(40));
		assertThat(data.delivery(orderId)).isEqualTo("FAILED:SEND_REJECTED:3");
		email.failure = null;
		assertThat(sendDue(NOW.plusDays(1))).isEqualTo(new Summary(0, 0));
		assertThat(email.sent).isEmpty();

		// 멈춘 라인은 관리자가 다시 보낸다.
		resend(orderId, "").andExpect(status().isOk())
				.andExpect(jsonPath("$.data.deliveryStatus").value("sent"))
				.andExpect(jsonPath("$.data.attempted").value(1))
				.andExpect(jsonPath("$.data.sentAt").exists());
		assertThat(line("RJ-1")).containsEntry("purchaseStage", "sent").containsEntry("deliveryStatus", "sent")
				.containsEntry("failureReason", null).containsEntry("attemptCount", 4);
		// 같은 요청을 다시 보내도 두 번 가지 않는다.
		resend(orderId, "").andExpect(jsonPath("$.data.attempted").value(0))
				.andExpect(jsonPath("$.data.deliveryStatus").doesNotExist())
				.andExpect(jsonPath("$.data.skippedLines[0].reason").value("ALREADY_SENT"));
		assertThat(email.sent).hasSize(1);
	}

	@Test
	void 갔는지_알_수_없으면_스스로_다시_보내지_않고_확인했다고_알린_때만_다시_보낸다() throws Exception {
		long orderId = data.order("UK-1", "PAID", THREE_DAYS_AGO, skuId);
		email.failure = new EmailSendException("timeout", null, false);

		assertThat(sendDue(NOW)).isEqualTo(new Summary(0, 1));
		assertThat(data.delivery(orderId)).isEqualTo("UNKNOWN:RESULT_UNKNOWN:1");
		email.failure = null;
		assertThat(sendDue(NOW.plusDays(1))).isEqualTo(new Summary(0, 0));

		resend(orderId, "").andExpect(jsonPath("$.data.attempted").value(0))
				.andExpect(jsonPath("$.data.skippedLines[0].reason").value("CONFIRMATION_REQUIRED"));
		assertThat(email.sent).isEmpty();
		resend(orderId, ",\"confirmedNotReceived\":true").andExpect(jsonPath("$.data.deliveryStatus").value("sent"));
		assertThat(email.sent).hasSize(1);
	}

	@Test
	void 보내다_서버가_꺼져_멈춘_라인은_결과_확인_필요가_된다() {
		long orderId = data.order("ST-1", "PAID", THREE_DAYS_AGO, skuId);
		email.whileSending = () -> {
			throw new OutOfMemoryError("테스트");
		};
		try {
			sendDue(NOW);
		} catch (OutOfMemoryError e) {
			// 보내는 도중에 꺼진 것을 흉내 낸다.
		}
		entityManager.flush();
		assertThat(data.delivery(orderId)).isEqualTo("SENDING:null:1");
		email.reset();

		assertThat(sendDue(LocalDateTime.now().plusMinutes(14))).isEqualTo(new Summary(0, 0));
		assertThat(sendDue(LocalDateTime.now().plusMinutes(16))).isEqualTo(new Summary(0, 1));
		assertThat(data.delivery(orderId)).isEqualTo("UNKNOWN:RESULT_UNKNOWN:1");
		assertThat(email.sent).isEmpty();
	}

	@Test
	void 메일이나_팩스_설정과_받을_곳이_없으면_보낸_것으로_적지_않고_채우면_보낸다() throws Exception {
		long byEmail = data.order("NC-1", "PAID", THREE_DAYS_AGO, skuId);
		long byFax = data.order("NC-2", "PAID", THREE_DAYS_AGO,
				data.sku("팩스 상품", data.supplier("팩스발주처", 2, "FAX", "02-9999-9999")));
		long noAddress = data.order("NC-3", "PAID", THREE_DAYS_AGO,
				data.sku("받을 곳 없는 상품", data.supplier("주소없는발주처", 2, "EMAIL", null)));
		email.configured = false;
		fax.configured = false;

		assertThat(sendDue(NOW)).isEqualTo(new Summary(0, 3));
		assertThat(data.delivery(byEmail)).isEqualTo("FAILED:EMAIL_NOT_CONFIGURED:0");
		assertThat(data.delivery(byFax)).isEqualTo("FAILED:FAX_NOT_CONFIGURED:0");
		assertThat(data.delivery(noAddress)).isEqualTo("FAILED:ORDER_CONTACT_MISSING:0");
		assertThat(line("NC-1")).containsEntry("sentAt", null).containsEntry("lastAttemptedAt", null)
				.containsEntry("deliveryNumber", null);
		// 이미 알린 설정 누락은 실행할 때마다 실패로 다시 알리지 않는다.
		assertThat(sendDue(NOW)).isEqualTo(new Summary(0, 0));
		resend(byEmail, "").andExpect(status().isOk())
				.andExpect(jsonPath("$.data.deliveryStatus").value("failed"))
				.andExpect(jsonPath("$.data.failureReason").value("EMAIL_NOT_CONFIGURED"));

		email.configured = true;
		fax.configured = true;
		assertThat(sendDue(NOW)).isEqualTo(new Summary(2, 0));
		assertThat(data.sentAt(byEmail)).isNotNull();
		assertThat(data.sentAt(byFax)).isNotNull();
	}

	@Test
	void 한_발주처가_실패해도_다른_발주처에는_보낸다() {
		data.order("IS-1", "PAID", THREE_DAYS_AGO, skuId);
		long byFax = data.order("IS-2", "PAID", THREE_DAYS_AGO,
				data.sku("팩스 상품", data.supplier("팩스발주처", 2, "FAX", "02-9999-9999")));
		email.failure = new IllegalStateException("예상하지 못한 실패");

		assertThat(sendDue(NOW)).isEqualTo(new Summary(1, 1));
		assertThat(data.sentAt(byFax)).isNotNull();
	}

	@Test
	void 재전송은_보내지_못한_라인만_받고_나머지는_이유와_함께_건너뛴다() throws Exception {
		long untried = data.order("RS-1", "PAID", NOW, skuId);
		long other = data.order("RS-2", "PAID", THREE_DAYS_AGO,
				data.sku("다른 상품", data.supplier("다른발주처", 2, "EMAIL", "other@example.com")));
		long unassigned = data.order("RS-3", "PAID", NOW, data.sku("발주처 없는 상품", null));
		long canceled = data.order("RS-4", "CANCELED", NOW, skuId);

		mockMvc.perform(post("/api/v1/admin/purchase-orders/resend").contentType(MediaType.APPLICATION_JSON).content("""
				{"supplierId":%d,"lineKeys":[{"orderId":%d,"lineIndex":0},{"orderId":%d,"lineIndex":0},
				 {"orderId":%d,"lineIndex":0},{"orderId":%d,"lineIndex":0},{"orderId":%d,"lineIndex":7}]}
				""".formatted(supplierId, untried, other, unassigned, canceled, untried)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.attempted").value(0))
				.andExpect(jsonPath("$.data.skipped").value(5))
				.andExpect(jsonPath("$.data.skippedLines[0].reason").value("NOT_FAILED"))
				.andExpect(jsonPath("$.data.skippedLines[1].reason").value("SUPPLIER_MISMATCH"))
				.andExpect(jsonPath("$.data.skippedLines[2].reason").value("SUPPLIER_UNASSIGNED"))
				.andExpect(jsonPath("$.data.skippedLines[3].reason").value("NOT_WAITING"))
				.andExpect(jsonPath("$.data.skippedLines[4].reason").value("NOT_FOUND"));
		assertThat(email.sent).isEmpty();

		mockMvc.perform(post("/api/v1/admin/purchase-orders/resend").contentType(MediaType.APPLICATION_JSON)
						.content("{\"supplierId\":999999,\"lineKeys\":[{\"orderId\":1,\"lineIndex\":0}]}"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SUPPLIER_NOT_FOUND"));
		for (String wrong : new String[] { "{\"lineKeys\":[{\"orderId\":1,\"lineIndex\":0}]}",
				"{\"supplierId\":1,\"lineKeys\":[]}", "{\"supplierId\":1,\"lineKeys\":[null]}" }) {
			mockMvc.perform(post("/api/v1/admin/purchase-orders/resend").contentType(MediaType.APPLICATION_JSON)
							.content(wrong))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		}
		mockMvc.perform(post("/api/v1/admin/purchase-orders/resend").with(user("buyer").roles("USER"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"supplierId\":1,\"lineKeys\":[{\"orderId\":1,\"lineIndex\":0}]}"))
				.andExpect(status().isForbidden());
	}

	@Test
	void 서버가_보내는_중인_라인은_직접_보냈다고_표시할_수_없고_실패한_라인은_표시하면_해결된다() throws Exception {
		long sending = data.order("MK-1", "PAID", THREE_DAYS_AGO, skuId);
		email.whileSending = () -> {
			entityManager.flush();
			try {
				markSent(sending).andExpect(jsonPath("$.data.updated").value(0))
						.andExpect(jsonPath("$.data.skippedLines[0].reason").value("NOT_WAITING"));
				resend(sending, "").andExpect(jsonPath("$.data.skippedLines[0].reason").value("IN_PROGRESS"));
			} catch (Exception e) {
				throw new AssertionError(e);
			}
		};
		assertThat(sendDue(NOW)).isEqualTo(new Summary(1, 0));
		assertThat(email.sent).hasSize(1);

		email.reset();
		email.failure = new EmailSendException("550", null, true);
		long failed = data.order("MK-2", "PAID", THREE_DAYS_AGO, skuId);
		sendDue(NOW);
		markSent(failed).andExpect(jsonPath("$.data.updated").value(1));
		assertThat(line("MK-2")).containsEntry("purchaseStage", "sent").containsEntry("deliveryStatus", null)
				.containsEntry("failureReason", null).containsEntry("attemptCount", 1);
		email.failure = null;
		assertThat(sendDue(NOW.plusDays(1))).isEqualTo(new Summary(0, 0));
	}

	private Summary sendDue(LocalDateTime now) {
		entityManager.clear();
		Summary summary = dispatcher.sendDue(now, () -> false);
		entityManager.flush();
		return summary;
	}

	private Map<String, Object> line(String orderNo) throws Exception {
		String body = mockMvc.perform(get("/api/v1/admin/purchase-orders").param("keyword", orderNo))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return JsonPath.<List<Map<String, Object>>>read(body, "$.data[*].lines[*]").get(0);
	}

	/** @param extra lineKeys 뒤에 붙일 항목 */
	private ResultActions resend(long orderId, String extra) throws Exception {
		return mockMvc.perform(post("/api/v1/admin/purchase-orders/resend").contentType(MediaType.APPLICATION_JSON)
				.content("{\"supplierId\":%d,\"lineKeys\":[{\"orderId\":%d,\"lineIndex\":0}]%s}".formatted(supplierId,
						orderId, extra)));
	}

	private ResultActions markSent(long orderId) throws Exception {
		return mockMvc.perform(post("/api/v1/admin/purchase-orders/mark-sent").contentType(MediaType.APPLICATION_JSON)
				.content("{\"lineKeys\":[{\"orderId\":%d,\"lineIndex\":0}]}".formatted(orderId)));
	}
}
