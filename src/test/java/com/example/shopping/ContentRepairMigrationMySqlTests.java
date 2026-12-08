package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** 손상 콘텐츠 격리와 약관 메타데이터 수정 마이그레이션(V56)은 MySQL 8.4에서 확인한다. */
@Testcontainers(disabledWithoutDocker = true)
class ContentRepairMigrationMySqlTests {

	@Container
	private static final GenericContainer<?> MYSQL = new GenericContainer<>("mysql:8.4")
			.withEnv("MYSQL_ROOT_PASSWORD", "root")
			.withCommand("--log-bin-trust-function-creators=1")
			.withExposedPorts(3306)
			.waitingFor(Wait.forLogMessage(".*ready for connections.*port: 3306.*", 1)
					.withStartupTimeout(Duration.ofMinutes(3)));

	@Test
	void 손상된_공개_문구는_숨기고_관리자_재입력_표시를_남기며_약관_본문은_보존한다() throws SQLException {
		String url = "jdbc:mysql://" + MYSQL.getHost() + ":" + MYSQL.getMappedPort(3306)
				+ "/content_repair?createDatabaseIfNotExist=true";
		flyway(url).target("55").load().migrate();
		try (Connection connection = DriverManager.getConnection(url, "root", "root")) {
			insertFixture(connection);
			flyway(url).load().migrate();

			assertThat(value(connection, "select status from product where id = 10001")).isEqualTo("HIDDEN");
			assertThat(value(connection, "select name from product where id = 10001")).isEqualTo("[관리자 재입력 필요]");
			assertThat(value(connection, "select description from product where id = 10024"))
					.startsWith("[관리자 재입력 필요]");
			assertThat(value(connection, "select status from product where id = 19999")).isEqualTo("ON_SALE");
			assertThat(value(connection, "select cast(visible as unsigned) from notice where id = 10001")).isEqualTo("0");
			assertThat(value(connection, "select title from notice where id = 10001")).isEqualTo("[관리자 재입력 필요]");
			assertThat(value(connection, "select cast(visible as unsigned) from faq where id = 10001")).isEqualTo("0");
			assertThat(value(connection, "select cast(visible as unsigned) from shop_event where id = 10001")).isEqualTo("0");

			Map<String, String> titles = Map.of(
					"TERMS", "이용약관", "PRIVACY", "개인정보 처리방침", "GUIDE", "이용안내", "SHIPPING", "배송 안내");
			for (Map.Entry<String, String> entry : titles.entrySet()) {
				assertThat(value(connection, "select version from legal_document where document_type = '"
						+ entry.getKey() + "'")).isEqualTo("1.0");
				assertThat(value(connection, "select title from legal_document where document_type = '"
						+ entry.getKey() + "'")).isEqualTo(entry.getValue());
				assertThat(value(connection, "select cast(published as unsigned) from legal_document where document_type = '"
						+ entry.getKey() + "'")).isEqualTo("0");
			}
			assertThat(value(connection, "select body from legal_document where document_type = 'TERMS'"))
					.isEqualTo("손상된 본문");
		}
	}

	private static void insertFixture(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.executeUpdate("""
					insert into product (id, created_at, updated_at, name, base_price, price_visible, status)
					values (10001, now(6), now(6), ' ABS EH-310', 1000, b'1', 'ON_SALE'),
					       (10013, now(6), now(6), ' KF94 1 (20)', 1000, b'1', 'ON_SALE'),
					       (10015, now(6), now(6), '   ', 1000, b'1', 'ON_SALE'),
					       (10020, now(6), now(6), '   ', 1000, b'1', 'ON_SALE'),
					       (10024, now(6), now(6), '   ', 1000, b'1', 'ON_SALE'),
					       (19999, now(6), now(6), '정상 상품', 1000, b'1', 'ON_SALE')
					""");
			statement.executeUpdate("""
					insert into notice (id, created_at, updated_at, title, content, pinned, visible)
					values (10001, now(6), now(6), '[]', '손상', b'0', b'1'),
					       (19999, now(6), now(6), '정상 공지', '내용', b'0', b'1')
					""");
			statement.executeUpdate("""
					insert into faq (id, category, question, answer, sort_order, visible)
					values (10001, '/', '      ?', '손상', 1, b'1'), (19999, '배송', '정상 질문?', '정상 답', 2, b'1')
					""");
			statement.executeUpdate("""
					insert into shop_event (id, created_at, updated_at, title, subtitle, eyebrow, hero_title,
					                       hero_description, body, search_keyword, start_at, end_at, visible, sort_order)
					values (10001, now(6), now(6), '  ', ' ', 'EVENT', ' ', '손상', '손상', '', now(6), now(6), b'1', 1)
					""");
			statement.executeUpdate("""
					insert into shop_event_section (event_id, sort_order, heading, body)
					values (10001, 1, ' ', '손상')
					""");
		}
		try (PreparedStatement insert = connection.prepareStatement("""
				insert into legal_document (created_at, updated_at, document_type, version, title, body, effective_at, published)
				values (now(6), now(6), ?, 'mock-1.0', ' ', '손상된 본문', '2026-11-04', b'1')
				""")) {
			for (String type : new String[] { "TERMS", "PRIVACY", "GUIDE", "SHIPPING" }) {
				insert.setString(1, type);
				insert.executeUpdate();
			}
		}
	}

	private static String value(Connection connection, String sql) throws SQLException {
		try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
			assertThat(result.next()).isTrue();
			return result.getString(1);
		}
	}

	private static FluentConfiguration flyway(String url) {
		return Flyway.configure().dataSource(url, "root", "root").locations("classpath:db/migration");
	}
}
