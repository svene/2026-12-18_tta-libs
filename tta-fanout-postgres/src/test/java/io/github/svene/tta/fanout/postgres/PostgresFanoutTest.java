package io.github.svene.tta.fanout.postgres;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Two replicas on one Postgres, and the ways the fan-out between them can fail. */
@Testcontainers
class PostgresFanoutTest {

	/** With a quote and capitals: the name goes into LISTEN as an identifier, into pg_notify as text. */
	private static final String CHANNEL = "Shop \"ui\" events";
	private static final String LISTEN_CONNECTIONS = "from pg_stat_activity where application_name = 'fanout-listen'";

	@Container
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

	private Replica a;
	private Replica b;

	@BeforeAll
	static void createUser() throws SQLException {
		// Not a superuser, whom no revoke stops
		sql("create role " + Replica.USER + " login password '" + Replica.PASSWORD + "'");
	}

	@BeforeEach
	void start() throws SQLException {
		a = Replica.start(POSTGRES.getJdbcUrl(), null, CHANNEL);
		b = Replica.start(POSTGRES.getJdbcUrl(), null, CHANNEL);
	}

	@AfterEach
	void stop() {
		a.close();
		b.close();
	}

	@Test
	void everyReplicaGetsEachMessageOnce_inOrder() {
		a.fanout.send("1");
		a.fanout.send("zwei €");
		b.fanout.send("3");

		await().untilAsserted(() -> {
			assertThat(a.messages).containsExactly("1", "zwei €", "3");
			assertThat(b.messages).containsExactly("1", "zwei €", "3");
		});
	}

	@Test
	void anotherChannelOfTheDatabase_isNotHeard() throws SQLException {
		try (Replica other = Replica.start(POSTGRES.getJdbcUrl(), null, "other")) {
			other.fanout.send("other");
			a.fanout.send("ours");
			await().untilAsserted(() -> {
				assertThat(other.messages).containsExactly("other");
				assertThat(b.messages).containsExactly("ours");
			});
		}
	}

	@Test
	void aListenerThatFails_stopsNeitherTheOthersNorTheLoop() {
		b.fanout.listen(message -> {
			throw new IllegalStateException("on purpose");
		}, () -> {
		});
		a.fanout.send("1");
		a.fanout.send("2");
		await().untilAsserted(() -> assertThat(b.messages).containsExactly("1", "2"));
	}

	@Test
	void killedListenConnections_reportAGap_andComeBack() throws SQLException {
		sql("select pg_terminate_backend(pid) " + LISTEN_CONNECTIONS);
		a.awaitGaps(2);
		b.awaitGaps(2);

		a.fanout.send("after");
		await().untilAsserted(() -> {
			assertThat(a.messages).containsExactly("after");
			assertThat(b.messages).containsExactly("after");
		});
	}

	@Test
	void aSilentListenConnection_isFoundByTheProbe() throws Exception {
		try (var proxy = new SilentProxy(POSTGRES.getHost(), POSTGRES.getFirstMappedPort());
				Replica c = Replica.start(POSTGRES.getJdbcUrl(),
					"jdbc:postgresql://localhost:" + proxy.port() + "/" + POSTGRES.getDatabaseName(), CHANNEL)) {
			// Longer than probe-after: an idle connection that answers the probes stays
			Thread.sleep(1500);
			assertThat(c.gaps).hasValue(1);

			proxy.silenceOpenConnections();
			a.fanout.send("lost");
			c.awaitGaps(2);
			a.fanout.send("after");
			await().untilAsserted(() -> assertThat(c.messages).containsExactly("after"));
		}
	}

	@Test
	void pgNotifyRefused_onlyTheSendingReplicaGetsTheMessage() throws SQLException {
		sql("revoke execute on function pg_notify(text, text) from public");
		try {
			a.fanout.send("refused");
			assertThat(a.messages).containsExactly("refused");
		} finally {
			sql("grant execute on function pg_notify(text, text) to public");
		}
		a.fanout.send("after");
		await().untilAsserted(() -> assertThat(b.messages).containsExactly("after"));
	}

	@Test
	void aMessageOf8000Bytes_isRefusedByPostgres_andStaysInTheSendingReplica() {
		String longest = "x".repeat(7999);
		// Bytes count, not characters
		String tooLong = "é".repeat(4000);

		a.fanout.send(tooLong);
		assertThat(a.messages).containsExactly(tooLong);

		a.fanout.send(longest);
		await().untilAsserted(() -> assertThat(b.messages).containsExactly(longest));
	}

	@Test
	void postgresCannotBeReached_sendingStaysLocal_andListeningKeepsTrying() throws Exception {
		int port;
		try (var free = new java.net.ServerSocket(0)) {
			port = free.getLocalPort();
		}
		try (Replica c = new Replica("jdbc:postgresql://localhost:" + port + "/none", null, CHANNEL)) {
			c.fanout.start();
			c.fanout.send("local");
			assertThat(c.messages).containsExactly("local");
			assertThat(c.gaps).hasValue(0);
		}
	}

	@Test
	void shutdown_endsTheListenConnectionAtOnce() throws SQLException {
		assertThat(count("select count(*) " + LISTEN_CONNECTIONS)).isEqualTo(2);

		long before = System.nanoTime();
		a.fanout.stop();
		assertThat(Duration.ofNanos(System.nanoTime() - before)).isLessThan(Duration.ofMillis(400));

		await().untilAsserted(() -> assertThat(count("select count(*) " + LISTEN_CONNECTIONS)).isEqualTo(1));
		b.fanout.send("after");
		await().untilAsserted(() -> assertThat(b.messages).containsExactly("after"));
		assertThat(a.messages).isEmpty();
		assertThat(a.gaps).hasValue(1);
	}

	@Test
	void shutdownWithoutAStart_doesNothing() throws SQLException {
		new Replica(POSTGRES.getJdbcUrl(), null, CHANNEL).close();
	}

	private static void sql(String sql) throws SQLException {
		try (Connection c = admin(); Statement s = c.createStatement()) {
			s.execute(sql);
		}
	}

	private static int count(String sql) throws SQLException {
		try (Connection c = admin(); Statement s = c.createStatement(); ResultSet r = s.executeQuery(sql)) {
			r.next();
			return r.getInt(1);
		}
	}

	private static Connection admin() throws SQLException {
		return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
	}
}
