package io.github.svene.tta.fanout.postgres;

import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** The primary dies and its hot standby takes over; both are in the URL. */
@Testcontainers
class FailoverTest {

	private static final Network NETWORK = Network.newNetwork();

	@Container
	static final PostgreSQLContainer PRIMARY = new PostgreSQLContainer("postgres:18")
		.withNetwork(NETWORK)
		.withNetworkAliases("primary")
		.withCopyToContainer(Transferable.of("""
			echo "host replication all all trust" >> "$PGDATA/pg_hba.conf"
			psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "create role %s login password '%s'"
			""".formatted(Replica.USER, Replica.PASSWORD)), "/docker-entrypoint-initdb.d/init.sh");

	@Container
	static final GenericContainer<?> STANDBY = new GenericContainer<>("postgres:18")
		.dependsOn(PRIMARY)
		.withNetwork(NETWORK)
		.withExposedPorts(5432)
		.withCreateContainerCmdModifier(c -> c.withUser("postgres").withEntrypoint("bash", "-c"))
		// An array: a single String would be split at its spaces
		.withCommand(new String[] {"pg_basebackup -h primary -U " + PRIMARY.getUsername() + " -D /tmp/standby -R -X stream"
			+ " && chmod 700 /tmp/standby && exec postgres -D /tmp/standby -c listen_addresses='*'"})
		.waitingFor(Wait.forLogMessage(".*ready to accept read-only connections.*", 1));

	@Test
	void theReplicasListenAtTheNewPrimary() throws Exception {
		String url = "jdbc:postgresql://" + PRIMARY.getHost() + ":" + PRIMARY.getFirstMappedPort() + ","
			+ STANDBY.getHost() + ":" + STANDBY.getMappedPort(5432) + "/" + PRIMARY.getDatabaseName()
			+ "?targetServerType=primary";
		try (Replica a = Replica.start(url, null, "events"); Replica b = Replica.start(url, null, "events")) {
			a.fanout.send("before");
			await().untilAsserted(() -> assertThat(b.messages).containsExactly("before"));

			PRIMARY.stop();
			a.fanout.send("no primary");
			assertThat(a.messages).containsExactly("before", "no primary");

			var promoted = STANDBY.execInContainer("pg_ctl", "promote", "-D", "/tmp/standby");
			assertThat(promoted.getExitCode()).as(promoted.toString()).isZero();
			a.awaitGaps(2);
			b.awaitGaps(2);
			await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
				a.fanout.send("after");
				assertThat(b.messages).contains("after");
			});
			assertThat(b.messages).doesNotContain("no primary");
		}
	}
}
