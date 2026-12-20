package io.github.svene.tta.nativeit;

import io.quarkus.test.junit.main.Launch;
import io.quarkus.test.junit.main.LaunchResult;
import io.quarkus.test.junit.main.QuarkusMainIntegrationTest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs the packaged application with a German default locale: the jar, or with {@code -Dnative} the native image. */
@QuarkusMainIntegrationTest
class PrintMessagesIT {

	@Test
	@Launch({})
	void messagesAreEnglish(LaunchResult result) {
		assertThat(result.getOutputStream()).contains(
			"locale: de",
			"[name]: must not be blank",
			"[price]: must be less than or equal to 9.50",
			"[seats]: too many seats");
	}
}
