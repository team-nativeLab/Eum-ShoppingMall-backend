package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 관리자 화면이 쓰는 값을 더하는 마이그레이션(V71·V72, #313)은 MySQL 8.4에서 확인한다. 기존 팝업의 표시 방식을 정하고,
 * 금액을 숨긴 상품만 보이게 바꾸며 그 목록을 남기고, 기존 발주처 주소는 건드리지 않는다.
 */
@Testcontainers(disabledWithoutDocker = true)
class AdminCatalogFieldsMigrationMySqlTests {

	@Container
	private static final GenericContainer<?> MYSQL = new GenericContainer<>("mysql:8.4")
			.withEnv("MYSQL_ROOT_PASSWORD", "root")
			.withCommand("--log-bin-trust-function-creators=1")
			.withExposedPorts(3306)
			.waitingFor(Wait.forLogMessage(".*ready for connections.*port: 3306.*", 1)
					.withStartupTimeout(Duration.ofMinutes(3)));

	@Test
	void 기존_팝업_상품_발주처를_규칙대로_전환한다() throws SQLException {
		String url = "jdbc:mysql://" + MYSQL.getHost() + ":" + MYSQL.getMappedPort(3306)
				+ "/catalog_fields?createDatabaseIfNotExist=true";
		flyway(url).target("70").load().migrate();
		try (Connection connection = DriverManager.getConnection(url, "root", "root")) {
			execute(connection, """
					insert into popup (id, title, image_url, body, visible, sort_order, created_at, updated_at) values
					(1, '', '/files/a.png', '', b'1', 0, now(), now()), (2, ' ', '/files/b.png', ' ', b'0', 0, now(), now()),
					(3, '제목', '/files/c.png', '', b'1', 0, now(), now()), (4, '', '/files/d.png', '내용', b'1', 0, now(), now()),
					(5, '제목', null, '내용', b'1', 0, now(), now()), (6, '', null, '', b'1', 0, now(), now())
					""");
			execute(connection, """
					insert into product (id, name, base_price, price_visible, status, created_at, updated_at) values
					(1, '공개', 1000, b'1', 'ON_SALE', now(), now()), (2, '비공개 금액', 1000, b'0', 'ON_SALE', now(), now()),
					(3, '숨긴 상품', 1000, b'0', 'HIDDEN', now(), now()), (4, '삭제한 상품', 1000, b'0', 'DELETED', now(), now())
					""");
			execute(connection, """
					insert into supplier (id, company_name, contact_name, contact_phone, contact_email, order_channel,
					                      order_email, address, memo, created_at, updated_at)
					values (1, '세이프산업', '담당', '0212345678', 'a@example.com', 'EMAIL', 'b@example.com',
					        '경기도 안산시 단원구 1, 2층', '', now(), now())
					""");

			flyway(url).target("72").load().migrate();

			assertThat(rows(connection, "select display_mode from popup order by id")).containsExactly("IMAGE_ONLY",
					"IMAGE_ONLY", "IMAGE_WITH_TEXT", "IMAGE_WITH_TEXT", "IMAGE_WITH_TEXT", "IMAGE_WITH_TEXT");
			assertThat(rows(connection, "select count(*) from product where price_visible = b'0'")).containsExactly("0");
			// 되돌릴 때 쓰도록 바꾼 상품만 남긴다.
			assertThat(rows(connection, "select product_id from product_price_visibility_backup order by product_id"))
					.containsExactly("2", "3", "4");
			assertThat(rows(connection, "select concat_ws('|', address, postal_code, address1, address2) from supplier"))
					.containsExactly("경기도 안산시 단원구 1, 2층");
			assertThat(rows(connection, "select postal_code from supplier")).containsExactly((String) null);

			// 이전 서버는 새 칸을 모르고 저장하므로, 값이 없어도 저장돼야 되돌릴 수 있다.
			execute(connection, """
					insert into popup (id, title, image_url, body, visible, sort_order, created_at, updated_at)
					values (7, '제목', null, '내용', b'1', 0, now(), now())
					""");
			assertThat(rows(connection, "select display_mode from popup where id = 7")).containsExactly("IMAGE_WITH_TEXT");
		}
	}

	private static void execute(Connection connection, String sql) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.executeUpdate(sql);
		}
	}

	private static List<String> rows(Connection connection, String sql) throws SQLException {
		List<String> rows = new ArrayList<>();
		try (Statement statement = connection.createStatement(); ResultSet resultSet = statement.executeQuery(sql)) {
			while (resultSet.next()) {
				rows.add(resultSet.getString(1));
			}
		}
		return rows;
	}

	private static FluentConfiguration flyway(String url) {
		return Flyway.configure().dataSource(url, "root", "root").locations("classpath:db/migration");
	}
}
