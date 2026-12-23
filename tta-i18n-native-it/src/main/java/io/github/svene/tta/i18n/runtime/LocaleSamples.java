package io.github.svene.tta.i18n.runtime;

import com.ibm.icu.util.ULocale;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Texts in every locale that ICU4J has, of every function. In this package, since {@link Translator} is not public. */
public final class LocaleSamples {

	private static final Map<String, String> MESSAGES = Map.of(
		"plural", ".input {$n :number} .match $n zero {{zero {$n}}} one {{one {$n}}} two {{two {$n}}} few {{few {$n}}} many {{many {$n}}} * {{other {$n}}}",
		"duration", "{$d :duration style=long} | {$d :duration} | {$d :duration style=narrow}",
		"time", "{$t :time} | {$t :time precision=second} | {$t :time precision=hour}");
	private static final String TIME = "2026-07-01T10:00:00Z";

	private LocaleSamples() {
	}

	public static List<String> lines() {
		List<String> lines = new ArrayList<>();
		for (ULocale locale : ULocale.getAvailableLocales()) {
			String tag = locale.toLanguageTag();
			var translator = new Translator(MESSAGES, tag);
			for (Number n : List.of(0, 1, 2, 3, 5, 11, 21, 1234567.891)) {
				lines.add(tag + " " + translator.translate("plural", Map.of("n", n), null));
			}
			for (String duration : List.of("P1Y2M3W4DT5H6M7.008009010S", "PT1H", "PT2M")) {
				lines.add(tag + " " + translator.translate("duration", Map.of("d", duration), null));
			}
			lines.add(tag + " " + translator.translate("time", Map.of("t", TIME), null)
				+ " | " + translator.formatDate(TIME) + " | " + translator.formatTime(TIME));
			lines.add(tag + " " + Texts.languageName(tag));
		}
		return lines;
	}
}
