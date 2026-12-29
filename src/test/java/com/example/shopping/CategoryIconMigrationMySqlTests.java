package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 기본 카테고리 아이콘을 채우는 마이그레이션(V70, #309)은 MySQL 8.4에서 확인한다. 비어 있는 기본 카테고리만 채우고,
 * 이미 정한 아이콘과 관리자가 만든 카테고리는 건드리지 않는다.
 */
@Testcontainers(disabledWithoutDocker = true)
class CategoryIconMigrationMySqlTests {

	@Container
	private static final GenericContainer<?> MYSQL = new GenericContainer<>("mysql:8.4")
			.withEnv("MYSQL_ROOT_PASSWORD", "root")
			.withCommand("--log-bin-trust-function-creators=1")
			.withExposedPorts(3306)
			.waitingFor(Wait.forLogMessage(".*ready for connections.*port: 3306.*", 1)
					.withStartupTimeout(Duration.ofMinutes(3)));

	@Test
	void 아이콘이_빈_기본_카테고리만_채운다() throws SQLException {
		String url = url("empty_icons");
		flyway(url).target("69").load().migrate();
		try (Connection connection = DriverManager.getConnection(url, "root", "root")) {
			insert(connection, """
					(1, '안전모', 'head-protection', null, 1, b'1'), (2, '보안경', 'eye-protection', null, 2, b'1'),
					(3, '안전장갑', 'hand-protection', null, 3, b'1'), (4, '방진마스크', 'respiratory-protection', null, 4, b'1'),
					(5, '안전화', 'foot-protection', null, 5, b'1'), (6, '귀마개', 'hearing-protection', null, 6, b'1'),
					(7, '직접 만든 카테고리', 'made-by-admin', null, 7, b'1'), (8, '주소 없는 카테고리', null, null, 8, b'1')
					""");

			flyway(url).load().migrate();

			Map<String, String> expected = new LinkedHashMap<>();
			expected.put("안전모", "hard-hat");
			expected.put("보안경", "glasses");
			expected.put("안전장갑", "hand");
			expected.put("방진마스크", "wind");
			expected.put("안전화", "footprints");
			expected.put("귀마개", "ear");
			expected.put("직접 만든 카테고리", null);
			expected.put("주소 없는 카테고리", null);
			assertThat(icons(connection)).isEqualTo(expected);
		}
	}

	@Test
	void 이미_정한_아이콘은_바꾸지_않는다() throws SQLException {
		String url = url("chosen_icons");
		flyway(url).target("69").load().migrate();
		try (Connection connection = DriverManager.getConnection(url, "root", "root")) {
			insert(connection, "(1, '안전모', 'head-protection', 'shield', 1, b'1'), "
					+ "(2, '보안경', 'eye-protection', null, 2, b'1')");

			flyway(url).load().migrate();

			assertThat(icons(connection)).isEqualTo(Map.of("안전모", "shield", "보안경", "glasses"));
		}
	}

	private static void insert(Connection connection, String rows) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.executeUpdate(
					"insert into category (id, name, slug, icon_key, sort_order, active) values " + rows);
		}
	}

	private static Map<String, String> icons(Connection connection) throws SQLException {
		Map<String, String> icons = new LinkedHashMap<>();
		try (Statement statement = connection.createStatement();
				ResultSet resultSet = statement.executeQuery("select name, icon_key from category order by id")) {
			while (resultSet.next()) {
				icons.put(resultSet.getString(1), resultSet.getString(2));
			}
		}
		return icons;
	}

	private static String url(String database) {
		return "jdbc:mysql://" + MYSQL.getHost() + ":" + MYSQL.getMappedPort(3306) + "/" + database
				+ "?createDatabaseIfNotExist=true";
	}

	private static FluentConfiguration flyway(String url) {
		return Flyway.configure().dataSource(url, "root", "root").locations("classpath:db/migration");
	}
}
