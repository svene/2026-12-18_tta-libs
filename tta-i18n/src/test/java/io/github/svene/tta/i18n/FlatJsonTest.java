package io.github.svene.tta.i18n;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FlatJsonTest {

	@Test
	void readsWhatItWrites() {
		Map<String, String> messages = Map.of("a", "\"\\ \n\r\t\b\u0001 ü 😀", "b.c", "");

		assertThat(FlatJson.parse(FlatJson.format(messages))).isEqualTo(messages);
		assertThat(FlatJson.parse(FlatJson.format(Map.of()))).isEmpty();
	}

	@Test
	void readsEveryEscape() {
		assertThat(FlatJson.parse(" { \"a\" : \"\\\"\\\\\\/\\b\\f\\n\\r\\t\\u00fC\" } ")).containsEntry("a", "\"\\/\b\f\n\r\tü");
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "[]", "{", "{\"a\"}", "{\"a\": 1}", "{\"a\": {}}", "{\"a\": \"b\",}", "{\"a\": \"b\"} x",
			"{\"a\": \"b", "{\"a\": \"\\x\"}", "{\"a\": \"\\u12\"}", "{\"a\": \"b\nc\"}", "{\"a\": \"b\", \"a\": \"c\"}"})
	void rejectsAnythingElse(String json) {
		assertThatThrownBy(() -> FlatJson.parse(json)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void namesTheFileAndTheLine(@TempDir Path folder) throws IOException {
		Path file = folder.resolve("de.json");
		Files.writeString(file, "{\n\t\"a\": 1\n}");

		assertThatThrownBy(() -> FlatJson.read(file)).hasMessageContaining("de.json").hasMessageContaining("line 2");

		Files.write(file, new byte[]{'{', '"', (byte) 0xFC, '"'});
		assertThatThrownBy(() -> FlatJson.read(file)).hasMessageContaining("de.json is not UTF-8");
	}
}
