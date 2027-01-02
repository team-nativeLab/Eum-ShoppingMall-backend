package com.example.shopping.domain.purchaseorder.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRepository;
import com.example.shopping.domain.purchaseorder.repository.PurchaseOrderLineRow;
import com.example.shopping.domain.purchaseorder.service.PurchaseOrderDeliveryStore.Mode;

/**
 * 같은 라인이 두 번 가지 않는지는 잠금과 읽기 시점에 달려 있어, 운영과 같은 MySQL 8.4(REPEATABLE READ)에서 확인한다(#314).
 * 스키마는 Flyway로 만들고 엔티티와 맞는지도 함께 검사한다.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(PurchaseOrderFixtures.Senders.class)
@Testcontainers(disabledWithoutDocker = true)
class PurchaseOrderAutoSendMySqlTests {

	@Container
	private static final GenericContainer<?> MYSQL = new GenericContainer<>("mysql:8.4")
			.withEnv("MYSQL_DATABASE", "shopping")
			.withEnv("MYSQL_ROOT_PASSWORD", "root")
			.withCommand("--log-bin-trust-function-creators=1")
			.withExposedPorts(3306)
			.waitingFor(Wait.forLogMessage(".*ready for connections.*port: 3306.*", 1)
					.withStartupTimeout(Duration.ofMinutes(3)));

	@DynamicPropertySource
	static void mysql(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", () -> url("shopping"));
		registry.add("spring.datasource.username", () -> "root");
		registry.add("spring.datasource.password", () -> "root");
		registry.add("spring.flyway.enabled", () -> "true");
		registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
	}

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transaction;

	@Autowired
	private PurchaseOrderDispatcher dispatcher;

	@Autowired
	private PurchaseOrderLineRepository lineRepository;

	@Autowired
	private PurchaseOrderFixtures.RecordingEmail email;

	private PurchaseOrderFixtures data;
	private long supplierId;
	private long skuId;

	@BeforeEach
	void setUp() {
		email.reset();
		for (String table : List.of("purchase_order_delivery", "order_item", "orders", "product_sku", "product",
				"supplier", "member")) {
			jdbcTemplate.update("delete from " + table);
		}
		data = new PurchaseOrderFixtures(jdbcTemplate);
		supplierId = data.supplier("세이프산업", 2, "EMAIL", "order@safe.example");
		skuId = data.sku("안전모", supplierId);
	}

	@Test
	void 동시에_보내도_한_라인은_한_번만_간다() throws Exception {
		List<Long> orderIds = new ArrayList<>();
		for (int i = 0; i < 20; i++) {
			orderIds.add(data.order("CC-" + i, "PAID", LocalDateTime.now().minusDays(3), skuId));
		}
		// 모두 같은 라인을 고른 뒤 동시에 보내기 시작한다.
		List<PurchaseOrderLineRow> picked = lineRepository.findWaitingLines();
		email.whileSending = () -> sleep(300);
		int threads = 4;
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
			List<Future<?>> results = new ArrayList<>();
			for (int i = 0; i < threads; i++) {
				results.add(executor.submit(() -> {
					start.await();
					return dispatcher.send(supplierId, picked, Mode.AUTO);
				}));
			}
			start.countDown();
			for (Future<?> result : results) {
				result.get(30, TimeUnit.SECONDS);
			}
		}

		assertThat(email.sent).singleElement().satisfies(mail -> assertThat(mail.title()).endsWith("(20건)"));
		assertThat(orderIds).allSatisfy(orderId -> {
			assertThat(data.sentAt(orderId)).isNotNull();
			assertThat(data.delivery(orderId)).isEqualTo("SENT:null:1");
		});
	}

	@Test
	void 취소가_먼저_시작됐으면_끝날_때까지_기다렸다가_취소된_주문을_뺀다() throws Exception {
		long kept = data.order("CX-1", "PAID", LocalDateTime.now().minusDays(3), skuId);
		long canceled = data.order("CX-2", "PAID", LocalDateTime.now().minusDays(3), skuId);
		List<PurchaseOrderLineRow> picked = lineRepository.findWaitingLines();
		CountDownLatch updated = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
			Future<?> cancel = executor.submit(() -> transaction.executeWithoutResult(status -> {
				jdbcTemplate.update("update orders set status = 'CANCEL_REQUESTED' where id = ?", canceled);
				updated.countDown();
				sleep(700);
			}));
			updated.await(10, TimeUnit.SECONDS);
			dispatcher.send(supplierId, picked, Mode.AUTO);
			cancel.get(10, TimeUnit.SECONDS);
		}

		assertThat(email.sent).singleElement().satisfies(mail -> assertThat(mail.text()).contains("CX-1")
				.doesNotContain("CX-2"));
		assertThat(data.sentAt(kept)).isNotNull();
		assertThat(data.sentAt(canceled)).isNull();
		assertThat(data.delivery(canceled)).isNull();
	}

	@Test
	void 꺼져_있던_발주처를_모두_켜고_되돌릴_목록을_남긴다() throws SQLException {
		String url = url("auto_order");
		flyway(url).target("72").load().migrate();
		try (Connection connection = DriverManager.getConnection(url, "root", "root");
				Statement statement = connection.createStatement()) {
			String insert = """
					insert into supplier (id, company_name, contact_name, contact_phone, contact_email, order_channel,
					                      order_email, address, memo, auto_order_enabled, created_at, updated_at)
					values (%d, '발주처', '담당', '0212345678', 'a@example.com', 'EMAIL', 'b@example.com', '', '', b'%d',
					        now(), now())
					""";
			statement.executeUpdate(insert.formatted(1, 0));
			statement.executeUpdate(insert.formatted(2, 1));

			flyway(url).target("73").load().migrate();

			assertThat(number(statement, "select count(*) from supplier where auto_order_enabled = b'0'")).isZero();
			assertThat(number(statement, "select sum(supplier_id) from supplier_auto_order_backup")).isEqualTo(1);
		}
	}

	private static long number(Statement statement, String sql) throws SQLException {
		try (ResultSet resultSet = statement.executeQuery(sql)) {
			resultSet.next();
			return resultSet.getLong(1);
		}
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static String url(String database) {
		return "jdbc:mysql://" + MYSQL.getHost() + ":" + MYSQL.getMappedPort(3306) + "/" + database
				+ "?createDatabaseIfNotExist=true";
	}

	private static FluentConfiguration flyway(String url) {
		return Flyway.configure().dataSource(url, "root", "root").locations("classpath:db/migration");
	}
}
