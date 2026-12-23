package io.github.svene.tta.fanout;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** One replica: a message goes straight to this replica's listeners, in the caller's thread. It has no gaps. */
@DefaultBean
@ApplicationScoped
public class LocalFanout implements Fanout {

	private static final Logger LOG = Logger.getLogger(LocalFanout.class);

	private final List<Consumer<String>> listeners = new CopyOnWriteArrayList<>();

	@Override
	public void send(String message) {
		for (Consumer<String> listener : listeners) {
			try {
				listener.accept(message);
			} catch (RuntimeException e) {
				LOG.error("FANOUT_LISTENER_FAILED", e);
			}
		}
	}

	@Override
	public void listen(Consumer<String> onMessage, Runnable onGap) {
		listeners.add(onMessage);
	}
}
