package io.github.svene.tta.i18n;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Against the Hibernate Validator of the Quarkus BOM, except where a test brings its own bundles. */
class ValidationMessagesWriterTest {

	private static final String SIZE = "jakarta.validation.constraints.Size.message";
	private static final String MIN = "jakarta.validation.constraints.Min.message";
	private static final String DECIMAL_MIN = "jakarta.validation.constraints.DecimalMin.message";
	private static final String DURATION_MAX = "org.hibernate.validator.constraints.time.DurationMax.message";
	private static final String LUHN_CHECK = "org.hibernate.validator.constraints.LuhnCheck.message";

	@TempDir
	private Path folder;

	@Test
	void writesOneFilePerLanguageNamedByItsTag() throws IOException {
		write();

		try (Stream<Path> files = Files.list(folder.resolve("out"))) {
			assertThat(files.map(file -> file.getFileName().toString()))
					.hasSize(27)
					.contains("en.json", "de.json", "pt-BR.json", "zh-CN.json", "zh-TW.json");
		}
	}

	@Test
	void everyMessageIsValidMessageFormat2WithoutEl() throws IOException {
		write();

		for (Map.Entry<String, Map<String, String>> catalog : output().entrySet()) {
			assertThat(catalog.getValue()).as(catalog.getKey()).isNotEmpty().allSatisfy((code, message) -> {
				assertThat(message).doesNotContain("${", "{validatedValue", "? '");
				assertThatCode(() -> MessageFormat2.parameters(message)).as(code).doesNotThrowAnyException();
			});
		}
	}

	@Test
	void englishIsComplete() throws IOException {
		Set<String> shipped;
		try (InputStream in = getClass().getResourceAsStream("/org/hibernate/validator/ValidationMessages.properties")) {
			shipped = new TreeSet<>(ElTable.properties(in).keySet());
		}
		// The validator puts this message together from several keys
		shipped.removeIf(code -> code.contains(".BitcoinAddress."));

		write();

		Map<String, Map<String, String>> catalogs = output();
		assertThat(catalogs.get("en"))
				.containsOnlyKeys(shipped)
				.containsEntry(SIZE, "size must be between {$min} and {$max}");
		catalogs.forEach((tag, messages) ->
				assertThat(catalogs.get("en").keySet()).as(tag).containsAll(messages.keySet()));
	}

	@Test
	void aLanguageKeepsItsGaps() throws IOException {
		write();

		assertThat(output().get("de")).hasSizeLessThan(output().get("en").size());
	}

	@Test
	void everyEntryOfTheElTableReplacesAMessageOfHibernateValidator() throws IOException {
		write();

		TreeSet<String> tagsWithEntries = new TreeSet<>();
		for (Map.Entry<String, Map<String, String>> catalog : output().entrySet()) {
			ElTable table = ElTable.of(catalog.getKey());
			for (String code : table.codes()) {
				tagsWithEntries.add(catalog.getKey());
				assertThat(table.source(code)).as(catalog.getKey() + " " + code).matches(BundleTextTest.EL);
				assertThat(catalog.getValue()).as(catalog.getKey()).containsEntry(code, table.message(code));
			}
		}
		assertThat(tagsWithEntries).hasSize(23);
	}

	@Test
	void anElMessageTakesTheAttributesOfItsConstraint() throws IOException {
		write();

		Map<String, String> english = output().get("en");
		assertThat(MessageFormat2.parameters(english.get(DECIMAL_MIN))).containsOnlyKeys("inclusive", "value");
		assertThat(MessageFormat2.parameters(english.get(DURATION_MAX))).containsOnlyKeys("inclusive", "duration");
		assertThat(MessageFormat2.parameters(english.get(LUHN_CHECK))).containsOnlyKeys("validatedValue");
	}

	@Test
	void theProjectsPropertiesWin() throws IOException {
		projectBundle("ValidationMessages.properties", SIZE + "={min} to {max}, please\ncom.acme.Sku.message=not a SKU");
		projectBundle("ValidationMessages_de.properties", SIZE + "=Größe {min} bis {max}");
		projectBundle("ValidationMessages_pt_BR.properties", "com.acme.Sku.message=SKU inválido");

		write();

		assertThat(output().get("en"))
				.containsEntry(SIZE, "{$min} to {$max}, please")
				.containsEntry("com.acme.Sku.message", "not a SKU");
		assertThat(output().get("de")).containsEntry(SIZE, "Größe {$min} bis {$max}").doesNotContainKey("com.acme.Sku.message");
		assertThat(output().get("pt-BR")).containsEntry("com.acme.Sku.message", "SKU inválido");
	}

	@Test
	void aLanguageOnlyTheProjectHasIsWrittenToo() throws IOException {
		messageFile("sv", "{}");
		projectBundle("ValidationMessages_sv.properties", SIZE + "=mellan {min} och {max}");

		write();

		assertThat(output().get("sv")).containsExactly(Map.entry(SIZE, "mellan {$min} och {$max}"));
	}

	@Test
	void unknownElFailsInALanguageTheProjectOffers() throws IOException {
		messageFile("az", "{}");

		assertThatThrownBy(this::write)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("az.json: " + MIN + ": it uses EL, in Hibernate Validator's ValidationMessages_az.properties")
				.hasMessageContaining("az.json: jakarta.validation.constraints.Max.message");
		assertThat(folder.resolve("out")).doesNotExist();
	}

	@Test
	void theMainLanguagesNeedNoOverride() throws IOException {
		for (String tag : new String[]{"en", "de", "fr", "it"}) {
			messageFile(tag, "{}");
		}

		write();

		for (String tag : new String[]{"en", "de", "fr", "it"}) {
			assertThat(ElTable.of(tag).codes()).as(tag).hasSize(7);
			assertThat(output().get(tag)).as(tag).hasSizeGreaterThanOrEqualTo(46);
		}
	}

	@Test
	void unknownElIsLeftOutOfALanguageTheProjectDoesNotOffer() throws IOException {
		messageFile("de", "{}");

		write();

		assertThat(output().get("az")).doesNotContainKey(MIN).containsKey(SIZE);
	}

	@Test
	void theProjectsMessageFileLiftsTheFailure() throws IOException {
		messageFile("az", """
				{"%s": "ən az {$value}", "jakarta.validation.constraints.Max.message": "ən çox {$value}"}""".formatted(MIN));

		write();

		assertThat(output().get("az")).doesNotContainKey(MIN);
	}

	@Test
	void aChangedSourceTextFailsTheBuild() throws IOException {
		hibernateValidatorBundle("ValidationMessages.properties",
				DECIMAL_MIN + "=has to be greater than ${inclusive == true ? 'or equal to ' : ''}{value}");

		assertThatThrownBy(() -> write(ownBundlesOnly()))
				.hasMessageContaining("en.json: " + DECIMAL_MIN + ": the text changed");

		messageFile("en", "{\"" + DECIMAL_MIN + "\": \"at least {$value}\"}");
		assertThatCode(() -> write(ownBundlesOnly())).doesNotThrowAnyException();
	}

	@Test
	void unknownElInTheProjectsPropertiesFailsTheBuild() throws IOException {
		hibernateValidatorBundle("ValidationMessages.properties", SIZE + "=size");
		projectBundle("ValidationMessages.properties", "com.acme.Sku.message=${validatedValue} is not a SKU");

		assertThatThrownBy(() -> write(ownBundlesOnly()))
				.hasMessageContaining("en.json: com.acme.Sku.message: it uses EL, in the project's ValidationMessages.properties");

		messageFile("en", "{\"com.acme.Sku.message\": \"{$validatedValue} is not a SKU\"}");
		assertThatCode(() -> write(ownBundlesOnly())).doesNotThrowAnyException();
	}

	@Test
	void aRegionNeedsTheMessagesOfItsBaseLanguage() throws IOException {
		messageFile("az-AZ", "{}");

		assertThatThrownBy(this::write).hasMessageContaining("az-AZ.json: " + MIN);
	}

	@Test
	void aClassPathWithoutHibernateValidatorIsAnError() throws IOException {
		assertThatThrownBy(() -> write(ownBundlesOnly())).hasMessageContaining("Hibernate Validator is not on the class path");
	}

	private void write() throws IOException {
		write(getClass().getClassLoader());
	}

	private ClassLoader ownBundlesOnly() {
		return null;
	}

	private void write(ClassLoader parent) throws IOException {
		Files.createDirectories(folder.resolve("messages"));
		Files.createDirectories(folder.resolve("classes"));
		try (URLClassLoader classPath = new URLClassLoader(new URL[]{folder.resolve("classes").toUri().toURL()}, parent)) {
			ValidationMessagesWriter.write(classPath, folder.resolve("messages"), folder.resolve("out"));
		}
	}

	private Map<String, Map<String, String>> output() throws IOException {
		Map<String, Map<String, String>> catalogs = new TreeMap<>();
		try (Stream<Path> files = Files.list(folder.resolve("out"))) {
			for (Path file : files.toList()) {
				catalogs.put(file.getFileName().toString().replace(".json", ""), FlatJson.read(file));
			}
		}
		return catalogs;
	}

	private void messageFile(String tag, String json) throws IOException {
		file("messages/" + tag + ".json", json);
	}

	private void projectBundle(String name, String properties) throws IOException {
		file("classes/" + name, properties);
	}

	private void hibernateValidatorBundle(String name, String properties) throws IOException {
		file("classes/org/hibernate/validator/" + name, properties);
	}

	private void file(String path, String content) throws IOException {
		Path file = folder.resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, content);
	}
}
