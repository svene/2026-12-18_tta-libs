package io.github.svene.tta.i18n;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.PropertyResourceBundle;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The hand-written MessageFormat 2 messages for those of Hibernate Validator's messages that use EL, which no browser
 * evaluates. One file per language, {@code el/<tag>.properties}, with two entries per Message code: {@code <code>.source},
 * the text as Hibernate Validator ships it, and {@code <code>}, the message that replaces it.
 */
final class ElTable {

	private static final String SOURCE = ".source";

	private final Map<String, String> entries;

	private ElTable(Map<String, String> entries) {
		this.entries = entries;
	}

	/** The table of one language; empty if it has none. */
	static ElTable of(String tag) throws IOException {
		try (InputStream in = ElTable.class.getResourceAsStream("el/" + tag + ".properties")) {
			return new ElTable(in == null ? Map.of() : properties(in));
		}
	}

	/** The entries of a properties file in UTF-8, or else ISO 8859-1, as {@link java.util.ResourceBundle} reads it. */
	static Map<String, String> properties(InputStream in) throws IOException {
		PropertyResourceBundle bundle = new PropertyResourceBundle(in);
		Map<String, String> entries = new HashMap<>();
		bundle.keySet().forEach(key -> entries.put(key, bundle.getString(key)));
		return entries;
	}

	/** Hibernate Validator's text that the entry for this code replaces, or null without an entry. */
	String source(String code) {
		return entries.get(code + SOURCE);
	}

	String message(String code) {
		return entries.get(code);
	}

	/** For the tests: every code with an entry. */
	Set<String> codes() {
		return entries.keySet().stream().filter(key -> !key.endsWith(SOURCE)).collect(Collectors.toSet());
	}
}
