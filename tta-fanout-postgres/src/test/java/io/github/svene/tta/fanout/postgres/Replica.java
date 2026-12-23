package io.github.svene.tta.fanout.postgres;

import io.agroal.api.AgroalDataSource;
import io.agroal.api.configuration.AgroalConnectionPoolConfiguration.ConnectionValidator;
import io.agroal.api.configuration.supplier.AgroalDataSourceConfigurationSupplier;
import io.agroal.api.security.NamePrincipal;
import io.agroal.api.security.SimplePassword;

import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.awaitility.Awaitility.await;

/** A fan-out with its own pool, as in one replica, and what its listener got. */
class Replica implements AutoCloseable {

	static final String USER = "app";
	static final String PASSWORD = "app-secret";

	final List<String> messages = new CopyOnWriteArrayList<>();
	final AtomicInteger gaps = new AtomicInteger();
	final PostgresFanout fanout;
	private final AgroalDataSource pool;

	/** Listening when it returns. */
	static Replica start(String url, String listenUrl, String channel) throws SQLException {
		Replica replica = new Replica(url, listenUrl, channel);
		replica.fanout.start();
		replica.awaitGaps(1);
		return replica;
	}

	Replica(String url, String listenUrl, String channel) throws SQLException {
		pool = AgroalDataSource.from(new AgroalDataSourceConfigurationSupplier().connectionPoolConfiguration(p -> p
			.maxSize(5)
			// As Quarkus sets it up with validate-on-borrow=true; Agroal alone has a validator that accepts everything
			.validateOnBorrow(true)
			.connectionValidator(ConnectionValidator.defaultValidator())
			.acquisitionTimeout(Duration.ofSeconds(5))
			.connectionFactoryConfiguration(f -> f
				.jdbcUrl(url)
				.principal(new NamePrincipal(USER))
				.credential(new SimplePassword(PASSWORD)))));
		fanout = new PostgresFanout(pool, channel, Optional.ofNullable(listenUrl), Duration.ofMillis(500));
		fanout.listen(messages::add, gaps::incrementAndGet);
	}

	void awaitGaps(int count) {
		await().atMost(Duration.ofSeconds(60)).until(() -> gaps.get() >= count);
	}

	@Override
	public void close() {
		fanout.stop();
		pool.close();
	}
}
