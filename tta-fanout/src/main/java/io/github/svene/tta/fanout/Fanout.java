package io.github.svene.tta.fanout;

import java.util.function.Consumer;

/**
 * Carries a message to every replica of the application, the sending one included. Messages are hints: one may be lost,
 * and then {@code onGap} is called, so whoever listens reads the current state again.
 * <p>
 * The default bean, {@link LocalFanout}, serves one replica. A bean of another artifact, such as
 * {@code tta-fanout-postgres}, replaces it by being on the runtime class path.
 */
public interface Fanout {

	/**
	 * Sends the message to every replica. Call it after the state it speaks of is committed. It may block, so not from
	 * an event loop. A failure to send is logged, never thrown: the message then goes to this replica's listeners only.
	 *
	 * @param message short, such as an event's name and an id: an implementation may refuse a long one (Postgres: from
	 *                8000 bytes)
	 */
	void send(String message);

	/**
	 * Registers a listener of this replica. Call it at startup, e.g. in an observer of {@code StartupEvent}.
	 *
	 * @param onMessage gets each message, also this replica's own
	 * @param onGap     called each time messages may have been missed: after every (re)connect, the first included
	 */
	void listen(Consumer<String> onMessage, Runnable onGap);
}
