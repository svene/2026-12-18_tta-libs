package io.github.svene.tta.i18n.nativeit;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.svene.tta.i18n.runtime.LocaleSamples;
import io.github.svene.tta.i18n.runtime.Texts;
import io.github.svene.tta.i18n.runtime.UserLanguage;
import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.annotations.QuarkusMain;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Prints a text of the generated {@code Msg}, compares the recorded texts (the first argument) with its own, and writes
 * the texts of every locale to a file (the second).
 */
@QuarkusMain
public class PrintTexts implements QuarkusApplication {

	private static final ObjectMapper JSON = new ObjectMapper();

	@Override
	public int run(String... args) throws IOException {
		UserLanguage german = Msg.LANGUAGES.choose(null, "de-CH");
		System.out.println("msg: " + Texts.in(german, () -> Msg.reservationTableGuests(Msg.name("Miller"), Msg.persons(12345))));
		compareWithRecorded(Path.of(args[0]));
		Files.write(Path.of(args[1]), LocaleSamples.lines());
		return 0;
	}

	private static void compareWithRecorded(Path file) throws IOException {
		int same = 0;
		int different = 0;
		try (var in = new GZIPInputStream(new FileInputStream(file.toFile()))) {
			for (JsonNode one : JSON.readTree(in).get("cases")) {
				if (!one.has("code")) continue;
				UserLanguage language = Msg.LANGUAGES.choose(one.get("tag").asText(), one.get("formatTag").asText());
				Map<String, Object> params = JSON.convertValue(one.get("params"), new TypeReference<>() {});
				String text = Texts.in(language, () -> Texts.translate(one.get("code").asText(), params, null));
				if (text.equals(one.get("text").asText())) {
					same++;
				} else if (different++ < 5) {
					System.out.println(one + "\n   but " + text);
				}
			}
		}
		System.out.println("recorded: " + same + " same, " + different + " different");
	}
}
