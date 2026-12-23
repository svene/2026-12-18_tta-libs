package io.github.svene.tta.i18n.runtime;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LanguagesTest {

	private static final Languages OFFERED = Languages.of("en", "de", "pt-BR");

	@Test
	void theLanguage_isTheCookies_elseTheBrowsersFirstWithACatalog_elseEnglish() {
		assertThat(OFFERED.choose("de", "en-US").language()).isEqualTo("de");
		assertThat(OFFERED.choose(null, "fr-FR,de,en").language()).isEqualTo("de");
		assertThat(OFFERED.choose(null, "fr-FR").language()).isEqualTo("en");
		assertThat(OFFERED.choose(null, null).language()).isEqualTo("en");
		assertThat(OFFERED.choose(null, "pt-br").language()).isEqualTo("pt-BR");
		for (String unknown : List.of("fr", "%", "", "-", "en;x")) {
			assertThat(OFFERED.choose(unknown, "de").language()).isEqualTo("de");
		}
	}

	@Test
	void theFormats_borrowTheRegionOfTheBrowsersLanguage() {
		assertThat(OFFERED.choose(null, "de-CH,en")).hasToString("de (de-CH)");
		assertThat(OFFERED.choose("de", "en-US,de-CH")).hasToString("de (de-CH)");
		assertThat(OFFERED.choose("de", "en-US")).hasToString("de (de)");
	}

	@Test
	void acceptLanguage_isReadByQ_thenInItsOrder() {
		assertThat(Languages.accepted("de-CH,de;q=0.9,en;q=0.8")).containsExactly("de-CH", "de", "en");
		assertThat(Languages.accepted("en;q=0.5, fr ; q=0.7, de")).containsExactly("de", "fr", "en");
		assertThat(Languages.accepted("de, *;q=0.1, en;q=0")).containsExactly("de");
		assertThat(Languages.accepted("not_a_tag, de;q=x, ;, , en")).containsExactly("en");
		assertThat(Languages.accepted("")).isEmpty();
	}

	@Test
	void aRegionAddsToItsLanguage_andEnglishFillsTheGaps() {
		UserLanguage brazilian = OFFERED.choose("pt-BR", null);
		assertThat(Texts.in(brazilian, () -> Texts.text("order.kitchen.title"))).isEqualTo("Cozinha (BR)");
		assertThat(Texts.in(brazilian, () -> Texts.text("order.form.quantity"))).isEqualTo("Quantidade");
		assertThat(Texts.in(brazilian, () -> Texts.text("order.kitchen.empty"))).isEqualTo("No orders yet.");
	}

	@Test
	void aLanguageWithoutItsFile_fails() {
		assertThatThrownBy(() -> Languages.of("en", "fr")).isInstanceOf(IllegalStateException.class).hasMessageContaining("messages/fr.json");
		assertThatThrownBy(() -> Languages.of("de")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("en is missing");
	}

	@Test
	void anyNumberOfMadeUpRegions_works() {
		for (int i = 0; i < 1000; i++) {
			UserLanguage language = OFFERED.choose(null, "de-x-a%d".formatted(i));
			assertThat(Texts.in(language, () -> Texts.translate("order.kitchen.title", Map.of(), null))).isEqualTo("Küche");
		}
	}
}
