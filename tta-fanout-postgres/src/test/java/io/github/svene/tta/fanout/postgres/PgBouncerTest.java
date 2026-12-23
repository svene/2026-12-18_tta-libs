package io.github.svene.tta.fanout.postgres;

import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** The datasource goes through PgBouncer with transaction pooling. */
@Testcontainers
class PgBouncerTest {

	private static final Network NETWORK = Network.newNetwork();

	@Container
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18")
		.withNetwork(NETWORK)
		.withNetworkAliases("postgres")
		.withCopyToContainer(Transferable.of("create role %s login password '%s'".formatted(Replica.USER, Replica.PASSWORD)),
			"/docker-entrypoint-initdb.d/init.sql");

	@Container
	static final GenericContainer<?> PGBOUNCER = new GenericContainer<>("edoburu/pgbouncer:v1.26.2-p0")
		.dependsOn(POSTGRES)
		.withNetwork(NETWORK)
		.withEnv("DB_HOST", "postgres")
		.withEnv("DB_USER", Replica.USER)
		.withEnv("DB_PASSWORD", Replica.PASSWORD)
		.withEnv("AUTH_TYPE", "scram-sha-256")
		.withEnv("POOL_MODE", "transaction")
		.withExposedPorts(5432);

	private static String pooled() {
		return "jdbc:postgresql://" + PGBOUNCER.getHost() + ":" + PGBOUNCER.getFirstMappedPort() + "/" + POSTGRES.getDatabaseName();
	}

	@Test
	void withListenUrl_sendingGoesThroughThePooler_andListeningPastIt() throws Exception {
		try (Replica a = Replica.start(pooled(), POSTGRES.getJdbcUrl(), "events");
				Replica b = Replica.start(pooled(), POSTGRES.getJdbcUrl(), "events")) {
			// More than pgjdbc's prepareThreshold of 5, from where it uses named statements
			List<String> sent = IntStream.range(0, 20).mapToObj(Integer::toString).toList();
			sent.forEach(a.fanout::send);
			await().untilAsserted(() -> {
				assertThat(a.messages).isEqualTo(sent);
				assertThat(b.messages).isEqualTo(sent);
			});
		}
	}
}
