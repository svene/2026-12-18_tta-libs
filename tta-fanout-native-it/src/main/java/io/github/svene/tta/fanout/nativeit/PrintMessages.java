package io.github.svene.tta.fanout.nativeit;

import io.agroal.api.AgroalDataSource;
import io.github.svene.tta.fanout.Fanout;
import io.quarkus.agroal.DataSource;
import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.runtime.annotations.QuarkusMain;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Sends a message, kills its own listen connection, sends another one, and prints what the listener gets. */
@QuarkusMain
public class PrintMessages implements QuarkusApplication {

	private static final BlockingQueue<String> RECEIVED = new LinkedBlockingQueue<>();

	@Inject
	Fanout fanout;

	@Inject
	@DataSource("shop")
	AgroalDataSource shop;

	static void listen(@Observes StartupEvent event, Fanout fanout) {
		fanout.listen(message -> RECEIVED.add("message " + message), () -> RECEIVED.add("gap"));
	}

	@Override
	public int run(String... args) throws Exception {
		printNext();
		fanout.send("one");
		printNext();
		try (var c = shop.getConnection(); var s = c.createStatement()) {
			s.execute("select pg_terminate_backend(pid) from pg_stat_activity where application_name = 'fanout-listen'");
		}
		printNext();
		fanout.send("two");
		printNext();
		return 0;
	}

	private static void printNext() throws InterruptedException {
		System.out.println("received: " + RECEIVED.poll(20, TimeUnit.SECONDS));
	}
}
