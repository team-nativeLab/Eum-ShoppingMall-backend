package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
 * 배너 3칸 고정 마이그레이션(V62, #285)은 MySQL 8.4에서 확인한다. 노출 중인 배너를 정렬 순서대로 앞의 세 개만 1~3번 칸에 두고
 * 숨긴 배너와 네 번째부터는 지운다.
 */
@Testcontainers(disabledWithoutDocker = true)
class BannerSlotMigrationMySqlTests {

	@Container
	private static final GenericContainer<?> MYSQL = new GenericContainer<>("mysql:8.4")
			.withEnv("MYSQL_ROOT_PASSWORD", "root")
			.withCommand("--log-bin-trust-function-creators=1")
			.withExposedPorts(3306)
			.waitingFor(Wait.forLogMessage(".*ready for connections.*port: 3306.*", 1)
					.withStartupTimeout(Duration.ofMinutes(3)));

	@Test
	void 노출_중인_배너를_정렬_순서대로_세_칸에_두고_나머지는_지운다() throws SQLException {
		String url = "jdbc:mysql://" + MYSQL.getHost() + ":" + MYSQL.getMappedPort(3306)
				+ "/banner_slots?createDatabaseIfNotExist=true";
		flyway(url).target("61").load().migrate();
		try (Connection connection = DriverManager.getConnection(url, "root", "root")) {
			try (Statement statement = connection.createStatement()) {
				statement.executeUpdate("""
						insert into banner (id, created_at, updated_at, image_url, link_url, sort_order, visible)
						values (10, now(6), now(6), '/files/b.png', '/best', 2, b'1'),
						       (11, now(6), now(6), '/files/a.png', null, 1, b'1'),
						       (12, now(6), now(6), '/files/hidden.png', null, 0, b'0'),
						       (13, now(6), now(6), '/files/c.png', null, 2, b'1'),
						       (14, now(6), now(6), '/files/d.png', null, 9, b'1')
						""");
			}
			flyway(url).load().migrate();

			assertThat(longs(connection, "select id from banner order by slot")).containsExactly(11L, 10L, 13L);
			assertThat(longs(connection, "select slot from banner order by slot")).containsExactly(1L, 2L, 3L);
			assertThat(longs(connection, """
					select count(*) from information_schema.columns
					where table_schema = database() and table_name = 'banner'
					  and column_name in ('sort_order', 'visible', 'link_url')
					""")).containsExactly(0L);
			// 기존 배너의 문구는 빈 값으로 시작한다.
			assertThat(longs(connection, "select count(*) from banner where title = '' and description = ''"))
					.containsExactly(3L);

			try (Statement statement = connection.createStatement()) {
				assertThatThrownBy(() -> statement.executeUpdate("""
						insert into banner (created_at, updated_at, slot, image_url) values (now(6), now(6), 4, '/files/x.png')
						""")).isInstanceOf(SQLException.class);
				assertThatThrownBy(() -> statement.executeUpdate("""
						insert into banner (created_at, updated_at, slot, image_url) values (now(6), now(6), 1, '/files/x.png')
						""")).isInstanceOf(SQLException.class);
			}
		}
	}

	private static List<Long> longs(Connection connection, String sql) throws SQLException {
		List<Long> values = new ArrayList<>();
		try (Statement statement = connection.createStatement(); ResultSet resultSet = statement.executeQuery(sql)) {
			while (resultSet.next()) {
				values.add(resultSet.getLong(1));
			}
		}
		return values;
	}

	private static FluentConfiguration flyway(String url) {
		return Flyway.configure().dataSource(url, "root", "root").locations("classpath:db/migration");
	}
}
