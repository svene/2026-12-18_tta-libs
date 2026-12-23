package io.github.svene.tta.fanout;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

class LocalFanoutTest {

	private final LocalFanout fanout = new LocalFanout();

	@Test
	void everyListenerGetsTheMessage_alsoAfterOneThatFails() {
		List<String> first = new ArrayList<>();
		List<String> second = new ArrayList<>();
		fanout.listen(first::add, () -> fail("no gap in one replica"));
		fanout.listen(message -> {
			throw new IllegalStateException("on purpose");
		}, () -> {
		});
		fanout.listen(second::add, () -> fail("no gap in one replica"));

		fanout.send("OrderPlaced");

		assertThat(first).containsExactly("OrderPlaced");
		assertThat(second).containsExactly("OrderPlaced");
	}
}
