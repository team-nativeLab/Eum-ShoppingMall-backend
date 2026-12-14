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
 * 주문 할인 내역 마이그레이션(V61, #283)은 MySQL 8.4에서 확인한다. 지금까지의 주문 할인은 모두 주문 쿠폰 할인이고,
 * 쿠폰 할인과 적립금을 주문 상품마다 나눠 합계가 주문과 같아야 반품 환불이 그 몫으로 계산된다.
 */
@Testcontainers(disabledWithoutDocker = true)
class OrderDiscountBackfillMySqlTests {

	@Container
	private static final GenericContainer<?> MYSQL = new GenericContainer<>("mysql:8.4")
			.withEnv("MYSQL_ROOT_PASSWORD", "root")
			.withCommand("--log-bin-trust-function-creators=1")
			.withExposedPorts(3306)
			.waitingFor(Wait.forLogMessage(".*ready for connections.*port: 3306.*", 1)
					.withStartupTimeout(Duration.ofMinutes(3)));

	@Test
	void 지금까지의_쿠폰_할인과_적립금을_주문_상품_금액_비율로_나누고_합계는_주문과_같다() throws SQLException {
		String url = "jdbc:mysql://" + MYSQL.getHost() + ":" + MYSQL.getMappedPort(3306)
				+ "/order_discount_backfill?createDatabaseIfNotExist=true";
		flyway(url).target("60").load().migrate();
		try (Connection connection = DriverManager.getConnection(url, "root", "root")) {
			insertFixture(connection);
			flyway(url).load().migrate();

			// 할인 1,000원을 상품 금액(10,000 : 20,000 : 30,001) 비율로, 적립금 700원은 할인 뒤 남은 금액 비율로 나눈다.
			assertThat(longs(connection, "select discount_amount from order_item where order_id = 1 order by id"))
					.containsExactly(166L, 333L, 501L);
			assertThat(longs(connection, "select points_amount from order_item where order_id = 1 order by id"))
					.containsExactly(116L, 234L, 350L);
			assertThat(longs(connection, "select discount_amount from order_item where order_id = 3 order by id"))
					.containsExactly(333L, 333L, 334L);
			assertThat(longs(connection, "select points_amount from order_item where order_id = 3 order by id"))
					.containsExactly(166L, 167L, 167L);
			// 할인도 적립금도 쓰지 않은 주문은 0
			assertThat(longs(connection, "select discount_amount + points_amount from order_item where order_id = 2"))
					.containsExactly(0L);

			assertThat(longs(connection, "select coupon_discount_amount from orders order by id"))
					.containsExactly(1000L, 0L, 1000L);
			assertThat(longs(connection,
					"select business_discount_amount + first_purchase_discount_amount from orders order by id"))
					.containsExactly(0L, 0L, 0L);
			// 주문마다 나눈 몫의 합계가 주문의 할인·적립금과 같고, 상품마다 할인 + 적립금이 그 상품 금액을 넘지 않는다.
			assertThat(longs(connection, """
					select count(*) from orders o
					where o.discount_amount <> (select sum(i.discount_amount) from order_item i where i.order_id = o.id)
					   or o.points_used <> (select sum(i.points_amount) from order_item i where i.order_id = o.id)
					""")).containsExactly(0L);
			assertThat(longs(connection,
					"select count(*) from order_item where discount_amount + points_amount > order_price * quantity"))
					.containsExactly(0L);
			assertThat(longs(connection, "select count(*) from order_item where member_coupon_id is not null"))
					.containsExactly(0L);
		}
	}

	private static void insertFixture(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.executeUpdate("""
					insert into member (id, created_at, updated_at, email, password_hash, name, role, status)
					values (1, now(6), now(6), 'buyer@example.com', 'not-used', '구매자', 'USER', 'ACTIVE')
					""");
			statement.executeUpdate("""
					insert into product (id, created_at, updated_at, name, base_price, price_visible, status)
					values (1, now(6), now(6), '안전모', 1000, b'1', 'ON_SALE')
					""");
			statement.executeUpdate("""
					insert into product_sku (id, product_id, option_name, price, stock, version)
					values (1, 1, '기본', 1000, 10, 0)
					""");
			statement.executeUpdate("""
					insert into orders (id, created_at, updated_at, order_no, member_id, status, total_amount,
					                    item_amount, discount_amount, points_used, shipping_fee, order_name, expires_at,
					                    version)
					values (1, now(6), now(6), 'ORDER-1', 1, 'PAID', 58301, 60001, 1000, 700, 0, '안전모 외 2건', now(6), 0),
					       (2, now(6), now(6), 'ORDER-2', 1, 'PAID', 8000, 5000, 0, 0, 3000, '안전모', now(6), 0),
					       (3, now(6), now(6), 'ORDER-3', 1, 'DELIVERED', 8500, 10000, 1000, 500, 0, '안전모 외 2건',
					        now(6), 0)
					""");
			statement.executeUpdate("""
					insert into order_item (order_id, sku_id, product_name, option_name, order_price, quantity, status)
					values (1, 1, '안전모', '기본', 10000, 1, 'ORDERED'),
					       (1, 1, '안전모', '기본', 10000, 2, 'ORDERED'),
					       (1, 1, '안전모', '기본', 30001, 1, 'ORDERED'),
					       (2, 1, '안전모', '기본', 5000, 1, 'ORDERED'),
					       (3, 1, '안전모', '기본', 3333, 1, 'ORDERED'),
					       (3, 1, '안전모', '기본', 3333, 1, 'ORDERED'),
					       (3, 1, '안전모', '기본', 3334, 1, 'ORDERED')
					""");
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
