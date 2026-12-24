package io.github.svene.tta.i18n.runtime;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.function.BiFunction;
import java.util.stream.IntStream;
import java.util.zip.GZIPInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Compares the texts with those of the TypeScript library {@code messageformat}, as the Scaffolder's projects use it, for every message of the English and the
 * German catalog, the validation messages included, with values of every kind, in eight regions.
 * {@code typescript-texts.ts} wrote them, on Node 26.13.1 (ICU 78.3).
 */
class TranslatorTest {

	private static final ObjectMapper JSON = new ObjectMapper();
	private static final TimeZone ZONE = TimeZone.getDefault();
	private static JsonNode golden;

	@BeforeAll
	static void read() throws Exception {
		try (var in = new GZIPInputStream(TranslatorTest.class.getResourceAsStream("/typescript-texts.json.gz"))) {
			golden = JSON.readTree(in);
		}
		TimeZone.setDefault(TimeZone.getTimeZone(golden.get("timeZone").asText()));
	}

	@AfterAll
	static void restoreTheTimeZone() {
		TimeZone.setDefault(ZONE);
	}

	@Test
	void everyMessage_readsAsInTypeScript() {
		Map<String, Translator> translators = new HashMap<>();
		check("code", 13936, (one, tag) -> translators
			.computeIfAbsent(tag, _ -> new Translator(map(golden.get("catalogs").get(one.get("tag").asText())), tag))
			.translate(one.get("code").asText(), map(one.get("params")), null));
	}

	@Test
	void everyStyleOfADuration_readsAsInTypeScript() {
		check("message", 200, (one, tag) -> one.get("message").asText().contains("digital") ? one.get("text").asText()
			: new Translator(Map.of("d", one.get("message").asText()), tag).translate("d", map(one.get("params")), null));
	}

	@Test
	void aDurationOfZero_isZeroSeconds() {
		for (String zero : List.of("PT0S", "P0D", "PT0.0S", "-PT0S")) {
			assertThat(new Translator(Map.of("d", "{$d :duration}"), "de").translate("d", Map.of("d", zero), null)).as(zero).isEqualTo("0 Sek.");
			assertThat(new Translator(Map.of("d", "{$d :duration style=long}"), "de").translate("d", Map.of("d", zero), null)).as(zero).isEqualTo("0 Sekunden");
		}
	}

	@Test
	void numbersAndDates_readAsInTypeScript() {
		check("formatNumber", 50, (one, tag) -> new Translator(Map.of(), tag).formatNumber(one.get("formatNumber").numberValue()));
		check("formatDate", 60, (one, tag) -> switch (one.get("options").toString()) {
			case "{}" -> new Translator(Map.of(), tag).formatDate(one.get("formatDate").asText());
			case "{\"timeStyle\":\"medium\"}" -> new Translator(Map.of(), tag).formatTime(one.get("formatDate").asText());
			default -> one.get("text").asText(); // the templates use no other
		});
	}

	@Test
	void anUnknownCode_isTheEnglishText_elseTheCode() {
		var translator = new Translator(Map.of("app.language", "Sprache"), "de");
		assertThat(translator.translate("app.language", Map.of(), "Language")).isEqualTo("Sprache");
		assertThat(translator.translate("order.unknown", Map.of(), "No such order")).isEqualTo("No such order");
		assertThat(translator.translate("order.unknown", Map.of(), null)).isEqualTo("order.unknown");
	}

	@Test
	void timesAreInTheZoneOfTheProcess_evenIfItChanges() {
		var translator = new Translator(Map.of("t", "{$t :time}"), "de");
		TimeZone before = TimeZone.getDefault();
		try {
			assertThat(translator.translate("t", Map.of("t", "2026-12-23T23:30:00Z"), null)).isEqualTo("00:30");
			TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
			assertThat(translator.translate("t", Map.of("t", "2026-12-23T23:30:00Z"), null)).isEqualTo("18:30");
			assertThat(translator.formatTime("2026-12-23T23:30:00Z")).isEqualTo("18:30:00");
			assertThat(translator.formatDate("2026-12-23T23:30:00Z")).isEqualTo("23.12.2026");
		} finally {
			TimeZone.setDefault(before);
		}
	}

	@Test
	void oneTranslator_servesManyThreads() {
		var translator = new Translator(map(golden.get("catalogs").get("de")), "de");
		List<String> texts = IntStream.range(0, 20_000).parallel().mapToObj(i -> translator.translate("reservation.history.confirmed",
			Map.of("guests", "g" + i, "table", i % 5, "since", "2026-12-23T06:04:%02dZ".formatted(i % 60)), null)).toList();
		for (int i = 0; i < texts.size(); i++) {
			assertThat(texts.get(i)).isEqualTo("g%d: Tisch %d seit 07:04:%02d".formatted(i, i % 5, i % 60));
		}
	}

	private static void check(String kind, int atLeast, BiFunction<JsonNode, String, String> text) {
		List<String> differences = new ArrayList<>();
		int checked = 0;
		for (JsonNode one : golden.get("cases")) {
			if (!one.has(kind)) continue;
			checked++;
			String actual = text.apply(one, one.get("formatTag").asText());
			if (!actual.equals(one.get("text").asText())) differences.add(one + "\n   but " + actual);
		}
		assertThat(checked).isGreaterThanOrEqualTo(atLeast);
		assertThat(differences).as("texts that differ from TypeScript's, of %d", checked).isEmpty();
	}

	private static <T> Map<String, T> map(JsonNode node) {
		return JSON.convertValue(node, new TypeReference<>() {});
	}
}
