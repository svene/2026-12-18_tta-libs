package io.github.svene.tta.i18n.runtime;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TextsTest {

	private static final Languages LANGUAGES = Languages.of("en", "de");
	private static final UserLanguage GERMAN = LANGUAGES.choose(null, "de-CH");

	@Test
	void texts_areInTheLanguage_withTheFormatsOfTheRegion() {
		assertThat(Texts.in(GERMAN, () -> Texts.text("reservation.table.guests", "name", "Zoë", "persons", 1))).isEqualTo("Zoë, 1 Person");
		assertThat(Texts.in(GERMAN, () -> Texts.text("reservation.table.guests", "name", "<b>", "persons", 12345))).isEqualTo("<b>, 12'345 Personen");
		assertThat(Texts.in(GERMAN, () -> Texts.formatNumber(1234.5))).isEqualTo("1'234.5");
		assertThat(Texts.in(GERMAN, Texts::shownLanguage)).isEqualTo("de");
	}

	@Test
	void aValueThatDoesNotFit_isItsName() {
		UserLanguage english = LANGUAGES.choose(null, null);
		assertThat(Texts.in(english, () -> Texts.text("reservation.table.guests", "name", null, "persons", null))).isEqualTo("null, {$persons} persons");
		assertThat(Texts.in(english, () -> Texts.text("reservation.table.guests"))).isEqualTo("{$name}, {$persons} persons");
	}

	@Test
	void languages_areNamedInTheirOwnLanguage() {
		assertThat(Stream.of("en", "de", "fr", "pt-BR").map(Texts::languageName)).containsExactly("English", "Deutsch", "français", "português (Brasil)");
	}

	@Test
	void theValidationMessages_areInTheCatalog() {
		assertThat(Texts.in(GERMAN, () -> Texts.translate("jakarta.validation.constraints.NotBlank.message", Map.of(), "x"))).isEqualTo("darf nicht leer sein");
	}

	@Test
	void outsideARequest_thereIsNoLanguage() {
		assertThatThrownBy(() -> Texts.text("app.name")).isInstanceOf(IllegalStateException.class).hasMessageContaining("Texts.in");
	}

	@Test
	void requestsAnsweredAtTheSameTime_eachHaveTheirOwn() {
		List<String> names = IntStream.range(0, 2000).parallel()
			.mapToObj(i -> Texts.in(LANGUAGES.choose(i % 2 == 0 ? "en" : "de", null), () -> Texts.text("order.kitchen.title"))).toList();
		for (int i = 0; i < names.size(); i++) assertThat(names.get(i)).isEqualTo(i % 2 == 0 ? "Kitchen" : "Küche");
	}

	@Test
	void aProblem_getsTheTextOfItsType_elseItsDetail_elseItsTitle() {
		assertThat(withTexts(problem("https://example.org/problems/table-not-occupied", "detail", null))).containsEntry("text", "Tisch 3 ist nicht besetzt.").containsEntry("table", 3);
		assertThat(withTexts(problem("https://example.org/problems/unknown", "detail", "Details"))).containsEntry("text", "Details");
		assertThat(withTexts(problem("https://example.org/problems/unknown", "detail", null))).containsEntry("text", "Title");
		assertThat(withTexts(problem("about:blank", "detail", "Details"))).doesNotContainKey("text");
	}

	@Test
	void aViolation_getsTheTextOfItsCode_elseItsDetail() {
		var errors = Arrays.asList(
			Map.of("detail", "English", "code", "jakarta.validation.constraints.Max.message", "params", Map.of("value", 2000)),
			Map.of("detail", "unknown", "code", "no.such.code"),
			Map.of("detail", "written out"),
			null);
		Map<String, Object> problem = problem("https://example.org/problems/invalid-input", "errors", errors);
		assertThat(withTexts(problem).get("errors")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST)
			.extracting(error -> error == null ? "null" : ((Map<?, ?>) error).get("text")).containsExactly("muss kleiner-gleich 2'000 sein", "unknown", null, "null");
		assertThat(problem.get("errors")).as("the original is unchanged").isEqualTo(errors);
	}

	private static Map<String, Object> problem(String type, String member, Object value) {
		Map<String, Object> problem = new LinkedHashMap<>(Map.of("type", type, "title", "Title", "table", 3));
		problem.put(member, value);
		return problem;
	}

	private static Map<String, Object> withTexts(Map<String, Object> problem) {
		return Texts.in(GERMAN, () -> ProblemTexts.withTexts(problem));
	}
}
