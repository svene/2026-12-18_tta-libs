package io.github.svene.tta.fanout.postgres;

import io.agroal.api.AgroalDataSource;
import io.agroal.api.configuration.AgroalConnectionFactoryConfiguration;
import io.agroal.api.security.AgroalSecurityProvider;
import io.github.svene.tta.fanout.Fanout;
import io.quarkus.agroal.DataSource;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Default;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptor;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;
import org.postgresql.Driver;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Sends with {@code pg_notify} on a pooled connection, and listens on one connection of its own, held by a virtual
 * thread. That connection must reach Postgres's primary directly: {@code LISTEN} works neither through PgBouncer's
 * transaction pooling, which loses it without an error, nor on a hot standby.
 * <p>
 * No failure of Postgres reaches the application: sending falls back to this replica's listeners, listening retries.
 * Only a wrong configuration, a datasource that does not exist, fails the start.
 */
@ApplicationScoped
public class PostgresFanout implements Fanout {

	private static final Logger LOG = Logger.getLogger(PostgresFanout.class);

	private static final long FIRST_DELAY_MS = 500;
	private static final long LONGEST_DELAY_MS = 10_000;

	private record Listener(Consumer<String> onMessage, Runnable onGap) {
	}

	private final List<Listener> listeners = new CopyOnWriteArrayList<>();
	private final AgroalDataSource dataSource;
	private final String channel;
	private final Optional<String> listenUrl;
	private final Duration probeAfter;

	private volatile Thread loop;

	/**
	 * @param dataSourceName the datasource to send with, and whose URL, credentials and driver properties the listen
	 *                       connection takes
	 * @param channel        Postgres scopes a channel to its database: applications that share one need different channels
	 * @param listenUrl      where to listen instead of the datasource's URL; set it when that one leads to a pooler
	 * @param probeAfter     how long the listen connection may be silent before it is probed, which finds one that died
	 *                       unnoticed
	 */
	@Inject
	PostgresFanout(@Any Instance<AgroalDataSource> dataSources,
			@ConfigProperty(name = "tta.fanout.postgres.datasource") Optional<String> dataSourceName,
			@ConfigProperty(name = "tta.fanout.postgres.channel", defaultValue = "tta_fanout") String channel,
			@ConfigProperty(name = "tta.fanout.postgres.listen-url") Optional<String> listenUrl,
			@ConfigProperty(name = "tta.fanout.postgres.probe-after", defaultValue = "10s") Duration probeAfter) {
		this(select(dataSources, dataSourceName), channel, listenUrl, probeAfter);
	}

	PostgresFanout(AgroalDataSource dataSource, String channel, Optional<String> listenUrl, Duration probeAfter) {
		this.dataSource = dataSource;
		this.channel = channel;
		this.listenUrl = listenUrl;
		this.probeAfter = probeAfter;
	}

	private static AgroalDataSource select(Instance<AgroalDataSource> dataSources, Optional<String> name) {
		var selected = name.isPresent()
			? dataSources.select(new DataSource.DataSourceLiteral(name.get()))
			: dataSources.select(Default.Literal.INSTANCE);
		if (selected.isUnsatisfied()) {
			throw new IllegalStateException(name.map(n -> "tta.fanout.postgres.datasource: there is no JDBC datasource '" + n + "'")
				.orElse("There is no default JDBC datasource: name one in tta.fanout.postgres.datasource"));
		}
		return selected.get();
	}

	/** After the application's own observers, which register the listeners: they are not to miss the first onGap. */
	void onStart(@Observes @Priority(Interceptor.Priority.PLATFORM_AFTER) StartupEvent event) {
		start();
	}

	void onStop(@Observes ShutdownEvent event) {
		stop();
	}

	void start() {
		loop = Thread.ofVirtual().name("fanout-listen").start(this::listenForever);
	}

	/** An interrupt closes the socket that a virtual thread reads from, so this does not wait for the next message. */
	void stop() {
		Thread running = loop;
		if (running == null) return;
		running.interrupt();
		try {
			running.join(Duration.ofSeconds(2));
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	@Override
	public void listen(Consumer<String> onMessage, Runnable onGap) {
		listeners.add(new Listener(onMessage, onGap));
	}

	@Override
	public void send(String message) {
		try (Connection c = dataSource.getConnection(); PreparedStatement s = c.prepareStatement("select pg_notify(?, ?)")) {
			s.setQueryTimeout(2);
			s.setString(1, channel);
			s.setString(2, message);
			s.execute();
		} catch (SQLException e) {
			LOG.warnf("FANOUT_SEND_FAILED only this replica gets the message: %s", e.getMessage());
			deliver(message);
		}
	}

	private void listenForever() {
		long delay = FIRST_DELAY_MS;
		while (!Thread.currentThread().isInterrupted()) {
			try (Connection c = connect()) {
				try (Statement s = c.createStatement()) {
					s.execute("LISTEN \"" + channel.replace("\"", "\"\"") + "\"");
				}
				LOG.infof("FANOUT_LISTENING channel=%s", channel);
				delay = FIRST_DELAY_MS;
				listeners.forEach(l -> safely(l.onGap()));
				receive(c);
			} catch (SQLException | RuntimeException e) {
				// RuntimeException: from a credentials provider, for example. Nothing would restart the loop.
				if (Thread.currentThread().isInterrupted()) return;
				LOG.warnf("FANOUT_LISTEN_LOST retry in about %d ms: %s", delay, e.getMessage());
				try {
					// Spread, so the replicas do not all come back at the same moment
					Thread.sleep((long) (delay * (0.7 + Math.random() * 0.6)));
				} catch (InterruptedException stop) {
					return;
				}
				delay = Math.min(delay * 2, LONGEST_DELAY_MS);
			}
		}
	}

	private void receive(Connection c) throws SQLException {
		PGConnection pg = c.unwrap(PGConnection.class);
		while (!Thread.currentThread().isInterrupted()) {
			PGNotification[] notifications = pg.getNotifications((int) probeAfter.toMillis());
			if (notifications == null || notifications.length == 0) {
				if (!c.isValid(5)) throw new SQLException("no answer to the probe");
				continue;
			}
			for (PGNotification n : notifications) {
				deliver(n.getParameter());
			}
		}
	}

	/** Not from the pool, which would take the connection back or close it for its age. */
	private Connection connect() throws SQLException {
		AgroalConnectionFactoryConfiguration config =
			dataSource.getConfiguration().connectionPoolConfiguration().connectionFactoryConfiguration();
		String url = listenUrl.orElse(config.jdbcUrl());
		Properties p = new Properties();
		p.putAll(config.jdbcProperties());
		p.putAll(credentials(config));
		p.setProperty("ApplicationName", "fanout-listen");
		p.setProperty("connectTimeout", "5");
		p.setProperty("loginTimeout", "10");
		// For LISTEN itself; getNotifications and isValid bring their own
		p.setProperty("socketTimeout", "5");
		Connection c = new Driver().connect(url, p);
		if (c == null) throw new SQLException("the URL to listen at is not one of Postgres");
		return c;
	}

	/** The way Agroal's pool reads them, so a Quarkus credentials provider works too, asked anew for each connection. */
	private static Properties credentials(AgroalConnectionFactoryConfiguration config) {
		List<Object> all = new ArrayList<>();
		if (config.principal() != null) all.add(config.principal());
		all.addAll(config.credentials());
		Properties result = new Properties();
		for (Object one : all) {
			for (AgroalSecurityProvider provider : config.securityProviders()) {
				Properties properties = provider.getSecurityProperties(one);
				if (properties != null) {
					result.putAll(properties);
					break;
				}
			}
		}
		return result;
	}

	private void deliver(String message) {
		listeners.forEach(l -> safely(() -> l.onMessage().accept(message)));
	}

	private static void safely(Runnable listener) {
		try {
			listener.run();
		} catch (RuntimeException e) {
			LOG.error("FANOUT_LISTENER_FAILED", e);
		}
	}
}
