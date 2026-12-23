package io.github.svene.tta.fanout.nativeit;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.Map;

public class PostgresResource implements QuarkusTestResourceLifecycleManager {

	private final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

	@Override
	public Map<String, String> start() {
		postgres.start();
		return Map.of(
			"quarkus.datasource.shop.jdbc.url", postgres.getJdbcUrl(),
			"quarkus.datasource.shop.username", postgres.getUsername(),
			"quarkus.datasource.shop.password", postgres.getPassword());
	}

	@Override
	public void stop() {
		postgres.stop();
	}
}
