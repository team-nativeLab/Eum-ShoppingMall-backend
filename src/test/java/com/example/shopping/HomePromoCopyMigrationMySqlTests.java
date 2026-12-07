package com.example.shopping;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 홈 프로모션 문구 복원 마이그레이션(V49, V50). V48까지 적용한 새 DB에 홈 편성을 넣고 나머지 마이그레이션을 적용해 결과를 본다.
 * 줄바꿈 문자열의 문자 집합과 JSON 함수 동작은 H2로 확인할 수 없어 운영과 같은 MySQL 8.4에서 돌린다. Docker가 없으면 건너뛴다.
 * 시나리오마다 DB를 따로 만든다(마이그레이션은 DB마다 한 번만 적용되므로).
 */
@Testcontainers(disabledWithoutDocker = true)
class HomePromoCopyMigrationMySqlTests {

	@Container
	private static final GenericContainer<?> MYSQL = new GenericContainer<>("mysql:8.4")
			.withEnv("MYSQL_ROOT_PASSWORD", "root")
			// RDS 파라미터 그룹과 같게, 바이너리 로그가 켜진 MySQL에서도 마이그레이션이 트리거를 만들 수 있게 한다(V25, #131).
			.withCommand("--log-bin-trust-function-creators=1")
			.withExposedPorts(3306)
			.waitingFor(Wait.forLogMessage(".*ready for connections.*port: 3306.*", 1)
					.withStartupTimeout(Duration.ofMinutes(3)));

	private static final JsonMapper JSON = JsonMapper.builder().build();

	// 운영 DB에 지금 저장된 세 카드(한글이 빠진 문구). 이미지·톤·이동 경로는 그대로 남아야 한다.
	private static final String BLUEPRINT_NOW = """
			{"id":"mock-promo-1","title":[" ",""],"description":"KF94 1  ","imageUrl":"/assets/web/promo-blueprint-v2.webp",\
			"tone":"dark","destination":"/category/respiratory-protection"}""";
	private static final String CONCRETE_NOW = """
			{"id":"mock-promo-2","title":[" ",""],"description":"  ","imageUrl":"/assets/web/promo-concrete-v2.webp",\
			"tone":"light","destination":"/category/hand-protection"}""";
	private static final String FOREST_NOW = """
			{"id":"mock-promo-3","title":[" "],"description":"   ","imageUrl":"/assets/web/promo-forest-v2.webp",\
			"tone":"dark","destination":"/discounts"}""";

	// 복원한 문구. 웹 목업(packages/api/src/mock/home.ts, c977d0cd의 부모)의 문구다. JSON 안이라 줄바꿈은 \\n으로 적었다.
	private static final String BLUEPRINT = """
			{"id":"mock-promo-1","title":["현장을 위한","맞춤 안전 솔루션"],"description":"공간과 환경에 맞는\\n최적의 솔루션을 제안합니다.",\
			"imageUrl":"/assets/web/promo-blueprint-v2.webp","tone":"dark","destination":"/category/respiratory-protection"}""";
	private static final String CONCRETE = """
			{"id":"mock-promo-2","title":["작은 변화가","큰 안전을 만듭니다."],"description":"안전맛집이 제안하는\\n안전 솔루션을 경험해 보십시오.",\
			"imageUrl":"/assets/web/promo-concrete-v2.webp","tone":"light","destination":"/category/hand-protection"}""";
	private static final String FOREST = """
			{"id":"mock-promo-3","title":["지속 가능한","안전의 가치"],"description":"지금도, 더 안전한 내일을 위해\\n안전맛집이 함께합니다.",\
			"imageUrl":"/assets/web/promo-forest-v2.webp","tone":"dark","destination":"/discounts"}""";

	// 관리자가 새로 만든 카드. 목 카드 ID가 아니므로 V50이 건드리지 않는다.
	private static final String EVENT = """
			{"id":"promo-1733500000000","title":["겨울 안전 기획전"],"description":"방한 보호구를\\n한곳에 모았습니다.",\
			"imageUrl":"/files/winter.png","tone":"light","destination":"/events/10002"}""";

	@Test
	void 운영_홈_편성의_세_카드에_문구를_넣고_다른_값은_그대로_둔다() throws SQLException {
		String saved = migrate("promo_prod", layout(BLUEPRINT_NOW, CONCRETE_NOW, FOREST_NOW));

		// V49가 CHAR(10)으로 만든 binary 설명("base64:type15:...")이 남지 않는다.
		assertThat(saved).doesNotContain("base64:");
		assertThat(JSON.readTree(saved)).isEqualTo(JSON.readTree(layout(BLUEPRINT, CONCRETE, FOREST)));
	}

	@Test
	void 카드_순서가_달라도_카드_ID로_찾아_그_카드에_넣는다() throws SQLException {
		// 카드가 세 개 이상이면 V49가 위치대로 다른 카드의 문구를 넣는다. V50이 카드 ID로 바로잡는다.
		String saved = migrate("promo_reordered", layout(FOREST_NOW, BLUEPRINT_NOW, CONCRETE_NOW));

		assertThat(JSON.readTree(saved)).isEqualTo(JSON.readTree(layout(FOREST, BLUEPRINT, CONCRETE)));
	}

	@Test
	void 목_카드_ID가_아닌_카드와_없는_카드는_건너뛴다() throws SQLException {
		// 카드가 두 개라 V49는 건너뛴다. V50은 있는 목 카드(mock-promo-2)만 바꾼다.
		String saved = migrate("promo_partial", layout(EVENT, CONCRETE_NOW));

		assertThat(JSON.readTree(saved)).isEqualTo(JSON.readTree(layout(EVENT, CONCRETE)));
	}

	/** V48까지 적용한 새 DB에 홈 편성을 넣고, 나머지 마이그레이션을 적용한 뒤 저장된 홈 편성을 읽는다. */
	private static String migrate(String database, String homeLayout) throws SQLException {
		String url = "jdbc:mysql://" + MYSQL.getHost() + ":" + MYSQL.getMappedPort(3306) + "/" + database
				+ "?createDatabaseIfNotExist=true";
		flyway(url).target("48").load().migrate();
		try (Connection connection = DriverManager.getConnection(url, "root", "root")) {
			try (PreparedStatement insert = connection.prepareStatement("""
					insert into site_setting (setting_key, created_at, updated_at, value_json)
					values ('home-layout', now(6), now(6), ?)
					""")) {
				insert.setString(1, homeLayout);
				insert.executeUpdate();
			}
			flyway(url).load().migrate();
			try (Statement select = connection.createStatement();
					ResultSet row = select.executeQuery(
							"select value_json from site_setting where setting_key = 'home-layout'")) {
				assertThat(row.next()).isTrue();
				return row.getString(1);
			}
		}
	}

	private static FluentConfiguration flyway(String url) {
		return Flyway.configure().dataSource(url, "root", "root").locations("classpath:db/migration");
	}

	/** 운영과 같은 모양의 홈 편성. 프로모션 카드 말고는 시나리오마다 같다. */
	private static String layout(String... promoBanners) {
		return """
				{"heroSlides":[{"id":"safe-tomorrow","eyebrow":"SAFE TOMORROW","title":["사람이 있는 곳에,","더 안전한 내일을."],
				  "description":"현장의 안전이, 모두의 일상을 지킵니다.\\n안전맛집이 안전한 세상을 연결합니다.",
				  "tagline":["안전이","연결하는","더 큰 가치,","안전맛집"],"imageUrl":"/assets/web/hero-v3.webp",
				  "destination":"/category/personal-protective-equipment","ctaLabel":"제품 둘러보기",
				  "secondaryCta":{"label":"회사소개 보기","destination":"/about"}}],
				 "promoBanners":[%s],
				 "serviceBenefits":[{"id":"mock-benefit-1","title":"10만 원 이상 무료배송","description":"제주·도서산간 제외",
				  "visible":true},{"id":"mock-benefit-2","title":"세금계산서 발행","description":"","visible":false}],
				 "featuredProductIds":[10001,10012,10013,10017]}
				""".formatted(String.join(",", promoBanners));
	}
}
