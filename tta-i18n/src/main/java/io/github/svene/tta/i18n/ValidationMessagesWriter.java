package io.github.svene.tta.i18n;

import java.io.IOException;
import java.io.InputStream;
import java.net.JarURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Writes the validation messages of Hibernate Validator and of the project as MessageFormat 2, one JSON file per
 * language ({@code <tag>.json}, Message code to message). It reads both from the class path: Hibernate Validator's
 * {@code org/hibernate/validator/ValidationMessages*.properties} and the project's {@code ValidationMessages*.properties},
 * whose entries win. A language keeps its gaps: filling them is the merge's job.
 *
 * <p>A message that can't be written in MessageFormat 2, because it uses EL that {@link ElTable} has no entry for, fails
 * the build, unless the project's own message file for that language overrides the code. In a language the project has no
 * message file for, the message is left out with a warning. English is always offered.
 */
public final class ValidationMessagesWriter {

	private static final String BUNDLE = "ValidationMessages";
	private static final String SUFFIX = ".properties";
	private static final String HIBERNATE_VALIDATOR = "org/hibernate/validator/";
	private static final String ENGLISH = "en";

	/** The validator puts this one's text together from several keys, so none of them is a Message code. */
	private static final String BITCOIN_ADDRESS = "org.hibernate.validator.constraints.BitcoinAddress.";

	private record Entry(String text, boolean projects, String origin) {
	}

	private final ClassLoader classPath;
	private final Map<String, Map<String, String>> projectMessages;
	private final List<String> problems = new ArrayList<>();

	private ValidationMessagesWriter(ClassLoader classPath, Map<String, Map<String, String>> projectMessages) {
		this.classPath = classPath;
		this.projectMessages = projectMessages;
	}

	/**
	 * The entry point for {@code exec-maven-plugin}.
	 *
	 * @param args the folder with the project's message files, e.g. {@code src/main/messages}, and the folder to write to,
	 *             e.g. {@code target/i18n}
	 * @throws IOException if a file can't be read or written
	 */
	public static void main(String... args) throws IOException {
		if (args.length != 2) {
			throw new IllegalArgumentException("usage: ValidationMessagesWriter <message folder> <output folder>");
		}
		write(Thread.currentThread().getContextClassLoader(), Path.of(args[0]), Path.of(args[1]));
	}

	static void write(ClassLoader classPath, Path messageFolder, Path outputFolder) throws IOException {
		ValidationMessagesWriter writer = new ValidationMessagesWriter(classPath, readMessageFolder(messageFolder));
		Map<String, Map<String, String>> catalogs = writer.catalogs();
		if (!writer.problems.isEmpty()) {
			throw new IllegalStateException("Validation messages without a MessageFormat 2 form. Write each one in the"
					+ " message file named, in " + messageFolder + ":\n- " + String.join("\n- ", writer.problems));
		}
		for (Map.Entry<String, Map<String, String>> catalog : catalogs.entrySet()) {
			FlatJson.write(outputFolder.resolve(catalog.getKey() + ".json"), catalog.getValue());
		}
	}

	private static Map<String, Map<String, String>> readMessageFolder(Path folder) throws IOException {
		Map<String, Map<String, String>> messages = new TreeMap<>();
		try (Stream<Path> files = Files.list(folder)) {
			for (Path file : files.sorted().toList()) {
				String name = file.getFileName().toString();
				if (name.endsWith(".json")) {
					messages.put(name.substring(0, name.length() - ".json".length()), FlatJson.read(file));
				}
			}
		}
		return messages;
	}

	private Map<String, Map<String, String>> catalogs() throws IOException {
		Map<String, Map<String, String>> shipped = hibernateValidatorBundles();
		TreeSet<String> tags = new TreeSet<>(projectMessages.keySet());
		// A region builds on its base language: pt-BR = pt + pt_BR
		projectMessages.keySet().forEach(tag -> tags.add(tag.split("-")[0]));
		shipped.keySet().forEach(suffix -> tags.add(tag(suffix)));
		tags.add(ENGLISH);

		Map<String, Map<String, String>> catalogs = new TreeMap<>();
		for (String tag : tags) {
			Map<String, Entry> entries = entries(tag, shipped);
			if (!entries.isEmpty()) {
				catalogs.put(tag, convert(tag, entries));
			}
		}
		return catalogs;
	}

	private static String tag(String suffix) {
		return suffix.isEmpty() ? ENGLISH : suffix.substring(1).replace('_', '-');
	}

	/** One language's entries. English is the root bundle, then {@code _en}, which Hibernate Validator ships empty. */
	private Map<String, Entry> entries(String tag, Map<String, Map<String, String>> shipped) throws IOException {
		String own = "_" + tag.replace('-', '_');
		List<String> suffixes = tag.equals(ENGLISH) ? List.of("", own) : List.of(own);
		Map<String, Entry> entries = new TreeMap<>();
		for (String suffix : suffixes) {
			shipped.getOrDefault(suffix, Map.of()).forEach((code, text) -> entries.put(code,
					new Entry(text, false, "Hibernate Validator's " + BUNDLE + suffix + SUFFIX)));
		}
		for (String suffix : suffixes) {
			try (InputStream in = classPath.getResourceAsStream(BUNDLE + suffix + SUFFIX)) {
				if (in != null) {
					ElTable.properties(in).forEach((code, text) -> entries.put(code,
							new Entry(text, true, "the project's " + BUNDLE + suffix + SUFFIX)));
				}
			}
		}
		entries.keySet().removeIf(code -> code.startsWith(BITCOIN_ADDRESS));
		return entries;
	}

	private Map<String, String> convert(String tag, Map<String, Entry> entries) throws IOException {
		ElTable table = ElTable.of(tag);
		Map<String, String> messages = new TreeMap<>();
		List<String> leftOut = new ArrayList<>();
		entries.forEach((code, entry) -> {
			String source = table.source(code);
			if (entry.text().equals(source)) {
				messages.put(code, table.message(code));
				return;
			}
			try {
				messages.put(code, BundleText.toMessageFormat2(entry.text()));
			} catch (IllegalArgumentException e) {
				List<String> missing = languagesWithout(tag, code);
				if (!isOffered(tag)) {
					leftOut.add(code);
				} else if (!missing.isEmpty()) {
					String reason = source != null && !entry.projects()
							? "the text changed since tta-i18n's message for it was written"
							: e.getMessage();
					problems.add("%s.json: %s: %s, in %s: %s".formatted(
							String.join(".json, ", missing), code, reason, entry.origin(), entry.text()));
				}
			}
		});
		if (!leftOut.isEmpty()) {
			System.out.println("[WARNING] tta-i18n: " + tag + ".json is written without " + String.join(", ", leftOut)
					+ ": no MessageFormat 2 form. This fails the build once the project has a message file " + tag + ".json.");
		}
		return messages;
	}

	private boolean isOffered(String tag) {
		return !offeredWith(tag).isEmpty();
	}

	/** The offered languages whose catalogs contain this one's messages: itself, and its regions. */
	private List<String> offeredWith(String tag) {
		TreeSet<String> offered = new TreeSet<>(projectMessages.keySet());
		offered.add(ENGLISH);
		offered.removeIf(language -> !language.equals(tag) && !language.startsWith(tag + "-"));
		return List.copyOf(offered);
	}

	/** Of those, the ones that would miss the code, because no message file of the project overrides it. */
	private List<String> languagesWithout(String tag, String code) {
		if (overrides(tag, code)) {
			return List.of();
		}
		return offeredWith(tag).stream().filter(language -> !overrides(language, code)).toList();
	}

	private boolean overrides(String tag, String code) {
		return projectMessages.getOrDefault(tag, Map.of()).containsKey(code);
	}

	/** Hibernate Validator's bundles by file name suffix: the empty one for the root bundle, then {@code _de} and so on. */
	private Map<String, Map<String, String>> hibernateValidatorBundles() throws IOException {
		URL root = classPath.getResource(HIBERNATE_VALIDATOR + BUNDLE + SUFFIX);
		if (root == null) {
			throw new IllegalStateException("Hibernate Validator is not on the class path: no "
					+ HIBERNATE_VALIDATOR + BUNDLE + SUFFIX);
		}
		if (root.openConnection() instanceof JarURLConnection jar) {
			try (FileSystem files = FileSystems.newFileSystem(Path.of(URI.create(jar.getJarFileURL().toString())))) {
				return readBundles(files.getPath(HIBERNATE_VALIDATOR));
			}
		}
		return readBundles(Path.of(URI.create(root.toString())).getParent());
	}

	private static Map<String, Map<String, String>> readBundles(Path folder) throws IOException {
		Map<String, Map<String, String>> bundles = new HashMap<>();
		try (Stream<Path> files = Files.list(folder)) {
			for (Path file : files.toList()) {
				String name = file.getFileName().toString();
				if (name.startsWith(BUNDLE) && name.endsWith(SUFFIX)) {
					try (InputStream in = Files.newInputStream(file)) {
						bundles.put(name.substring(BUNDLE.length(), name.length() - SUFFIX.length()), ElTable.properties(in));
					}
				}
			}
		}
		return bundles;
	}
}
