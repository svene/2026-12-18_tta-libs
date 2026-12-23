package io.github.svene.tta.i18n.nativeit;

import io.github.svene.tta.i18n.runtime.LocaleSamples;
import io.quarkus.test.junit.main.QuarkusMainIntegrationTest;
import io.quarkus.test.junit.main.QuarkusMainLauncher;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the packaged application: the jar, or with {@code -Dnative} the native image. There, missing locale data gives
 * English texts instead of an error, and the time zone is easily that of the build.
 */
@QuarkusMainIntegrationTest
class PrintTextsIT {

	@Test
	void textsAreThoseOfTypeScript_andOfTheJvmInEveryLocale(QuarkusMainLauncher launcher) throws IOException {
		Path locales = Path.of(System.getProperty("output.folder"), "locales.txt");
		Files.deleteIfExists(locales);
		var result = launcher.launch(System.getProperty("recorded.texts"), locales.toString());
		assertThat(result.exitCode()).isZero();
		assertThat(result.getOutput()).contains("msg: Miller, 12'345 Personen", "recorded: 13936 same, 0 different");
		assertThat(Files.readAllLines(locales)).hasSizeGreaterThan(10_000).isEqualTo(LocaleSamples.lines());
	}
}
