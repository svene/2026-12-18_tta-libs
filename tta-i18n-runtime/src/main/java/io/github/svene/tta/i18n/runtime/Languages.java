package io.github.svene.tta.i18n.runtime;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IllformedLocaleException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The languages an application offers, each with its complete Message catalog. The generated {@code Msg.LANGUAGES} is one.
 * <p>
 * A message is the first of: the project's, {@code messages/<tag>.json}; the validation messages, which
 * {@code ValidationMessagesWriter} of tta-i18n writes, {@code validation-messages/<tag>.json}; the English one. A region
 * such as pt-BR adds its messages to those of pt. Both folders are read from the class path.
 */
public final class Languages {

	private static final Pattern LANGUAGE_TAG = Pattern.compile("(?i)([a-z]{2,3}|[a-z]{5,8})(-.*)?");
	/** The format's tag comes from a request header, so anyone can make up new ones. */
	private static final int MAX_TRANSLATORS = 100;

	private final List<String> tags;
	private final Map<String, Map<String, String>> catalogs = new HashMap<>();
	/** One per language and format, kept for the messages it has parsed. */
	private final Map<Key, Translator> translators = new ConcurrentHashMap<>();

	private record Key(String language, String formatTag) {
	}

	private Languages(List<String> tags) {
		this.tags = tags;
		for (String tag : tags) {
			catalogs.put(tag, catalog(tag));
		}
	}

	/**
	 * Reads the Message catalogs of the languages.
	 *
	 * @param tags BCP 47 tags, {@code en} among them; each has a file {@code messages/<tag>.json}
	 */
	public static Languages of(String... tags) {
		List<String> all = List.of(tags);
		if (!all.contains("en")) {
			throw new IllegalArgumentException("en is missing: it is the language of a text that another one lacks");
		}
		return new Languages(all);
	}

	/** The tags of the languages, in the order given. */
	public List<String> tags() {
		return tags;
	}

	/**
	 * The User's language, the first of: the {@code lang} cookie (what they chose in a switcher), the browser's languages
	 * in their order, English. One that is not offered is passed over, so a cookie that names a language no longer offered
	 * does no harm.
	 *
	 * @param cookie         the cookie's value, or null
	 * @param acceptLanguage the {@code Accept-Language} header, or null
	 */
	public UserLanguage choose(String cookie, String acceptLanguage) {
		List<String> browser = accepted(acceptLanguage == null ? "" : acceptLanguage);
		String language = Stream.concat(Stream.of(cookie == null ? "" : cookie), browser.stream())
			.flatMap(this::match).findFirst().orElse("en");
		String formatTag = browser.stream().filter(tag -> base(tag).equals(base(language))).findFirst().orElse(language);
		return new UserLanguage(this, language, formatTag);
	}

	/** The offered tag for {@code tag}: the same, else the one of the language without its region. */
	private Stream<String> match(String tag) {
		return Stream.iterate(tag, shorter -> !shorter.isEmpty(), shorter -> shorter.substring(0, Math.max(shorter.lastIndexOf('-'), 0)))
			.flatMap(shorter -> tags.stream().filter(shorter::equalsIgnoreCase)).limit(1);
	}

	private static String base(String tag) {
		return tag.toLowerCase(Locale.ROOT).split("-")[0];
	}

	/**
	 * The languages of an Accept-Language header, the preferred one first: by {@code q}, then in their order. {@code *},
	 * {@code q=0} and anything that is no language tag are left out.
	 */
	static List<String> accepted(String header) {
		record Accepted(String tag, double q) {
		}
		List<Accepted> all = new ArrayList<>();
		for (String entry : header.split(",")) {
			String[] parts = entry.strip().split("\\s*;\\s*");
			if (parts.length == 0) continue; // ";"
			double q = Stream.of(parts).skip(1).filter(part -> part.regionMatches(true, 0, "q=", 0, 2)).findFirst()
				.map(part -> number(part.substring(2))).orElse(1.0);
			if (q > 0 && isLanguageTag(parts[0])) all.add(new Accepted(parts[0], q));
		}
		return all.stream().sorted(Comparator.comparingDouble(Accepted::q).reversed()).map(Accepted::tag).toList();
	}

	private static double number(String text) {
		try {
			return Double.parseDouble(text);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static boolean isLanguageTag(String tag) {
		try {
			new Locale.Builder().setLanguageTag(tag);
			return LANGUAGE_TAG.matcher(tag).matches();
		} catch (IllformedLocaleException e) {
			return false;
		}
	}

	Translator translator(UserLanguage language) {
		if (translators.size() >= MAX_TRANSLATORS) translators.clear();
		return translators.computeIfAbsent(new Key(language.language(), language.formatTag()),
			key -> new Translator(catalogs.get(key.language()), key.formatTag()));
	}

	private static Map<String, String> catalog(String tag) {
		Map<String, String> catalog = new HashMap<>();
		for (String each : tag.equals("en") ? List.of("en") : List.of("en", tag)) {
			String base = each.split("-")[0];
			for (String folder : List.of("validation-messages/", "messages/")) {
				// Every offered language has a file of its own: without it, it would silently be English.
				boolean required = folder.equals("messages/");
				catalog.putAll(read(folder + base + ".json", required && base.equals(each)));
				if (!base.equals(each)) catalog.putAll(read(folder + each + ".json", required));
			}
		}
		return Map.copyOf(catalog);
	}

	private static Map<String, String> read(String resource, boolean required) {
		ClassLoader context = Thread.currentThread().getContextClassLoader();
		ClassLoader loader = context != null ? context : Languages.class.getClassLoader();
		try (InputStream in = loader.getResourceAsStream(resource)) {
			if (in == null) {
				if (required) throw new IllegalStateException("no Message catalog " + resource + " on the class path");
				return Map.of();
			}
			return parse(in);
		} catch (IOException e) {
			throw new UncheckedIOException("cannot read the Message catalog " + resource, e);
		}
	}

	private static Map<String, String> parse(InputStream in) throws IOException {
		Map<String, String> messages = new LinkedHashMap<>();
		try (JsonParser json = new JsonFactory().createParser(in)) {
			if (json.nextToken() != JsonToken.START_OBJECT) throw new IOException("not a JSON object");
			while (json.nextToken() == JsonToken.FIELD_NAME) {
				String code = json.currentName();
				if (json.nextToken() != JsonToken.VALUE_STRING) throw new IOException(code + " is not a string");
				messages.put(code, json.getText());
			}
		}
		return messages;
	}
}
