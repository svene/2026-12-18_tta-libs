package io.github.svene.tta.fanout.nativeit;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.main.QuarkusMainIntegrationTest;
import io.quarkus.test.junit.main.QuarkusMainLauncher;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the packaged application: the jar, or with {@code -Dnative} the native image. The gap at the start shows that
 * the bean of tta-fanout-postgres replaced the default, which reports none.
 */
@QuarkusMainIntegrationTest
@QuarkusTestResource(PostgresResource.class)
class PrintMessagesIT {

	@Test
	void theMessagesGoThroughPostgres_onANamedDatasource(QuarkusMainLauncher launcher) {
		var result = launcher.launch();
		assertThat(result.exitCode()).isZero();
		assertThat(result.getOutput().lines().filter(line -> line.startsWith("received: "))).containsExactly(
			"received: gap", "received: message one", "received: gap", "received: message two");
	}
}
