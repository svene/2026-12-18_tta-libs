package io.github.svene.tta.i18n;

import javax.lang.model.SourceVersion;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.IllformedLocaleException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Checks the project's message files and writes {@code Msg.java}: one method per Message code of {@code en.json}, and for
 * each parameter name a type and a factory, so that {@code javac} rejects an unknown code and a missing, extra or swapped
 * parameter. The generated class needs {@code tta-i18n-runtime}.
 */
public final class JavaMessagesWriter {

	/** What tta-i18n-runtime can format: each function with its options and their values. */
	private static final Map<String, Map<String, Set<String>>> FUNCTIONS = new TreeMap<>(Map.of(
			"integer", Map.of(), "number", Map.of(), "string", Map.of(),
			"time", Map.of("precision", new TreeSet<>(Set.of("hour", "minute", "second"))),
			"duration", Map.of("style", new TreeSet<>(Set.of("long", "short", "narrow")))));

	/** Also the names that tta-i18n-runtime finds in a message. */
	private static final Pattern PARAMETER_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_.-]*");
	private static final Pattern URI = Pattern.compile("(?i)[a-z][a-z0-9+.-]*:.*", Pattern.DOTALL);
	private static final Set<String> OBJECT_METHODS =
			Stream.of(Object.class.getDeclaredMethods()).map(java.lang.reflect.Method::getName).collect(Collectors.toSet());

	private static final Pattern SOURCES = Pattern.compile(".*\\.(java|jhtml|jablona|jte)");
	private static final Set<String> NOT_SEARCHED = Set.of("target", "node_modules", "node", "dist", "test", "build");

	/** The type of a parameter's value, from the functions that annotate it. */
	private enum Kind {
		NUMBER("Number"), ISO_STRING("String"), TEXT_OR_NUMBER("?");

		private final String typeArgument;

		Kind(String typeArgument) {
			this.typeArgument = typeArgument;
		}
	}

	private record Message(String code, String text, Map<String, Kind> parameters) {
	}

	private final Path folder;
	private final List<String> problems = new ArrayList<>();

	private JavaMessagesWriter(Path folder) {
		this.folder = folder;
	}

	/**
	 * The entry point for {@code exec-maven-plugin}. It fails, and names the messages, for
	 * <ul>
	 * <li>a message that is not valid MessageFormat 2, or uses a function or an option that tta-i18n-runtime lacks;
	 * <li>a translation with a parameter that the English message doesn't have;
	 * <li>a translation of a code that neither {@code en.json} nor the validation messages have.
	 * </ul>
	 * It warns about codes that a language lacks, and about codes of {@code en.json} that no source uses.
	 *
	 * @param args the folder of the project's message files; the output folder of {@link ValidationMessagesWriter}, which
	 *             need not exist; the project's folder, to search for the codes in use; the package of {@code Msg}; the
	 *             source folder to write it to
	 * @throws IOException if a file can't be read or written
	 */
	public static void main(String... args) throws IOException {
		if (args.length != 5) {
			throw new IllegalArgumentException("usage: JavaMessagesWriter <message folder> <validation message folder> "
					+ "<project folder> <package> <output folder>");
		}
		new JavaMessagesWriter(Path.of(args[0])).write(Path.of(args[1]), Path.of(args[2]), args[3], Path.of(args[4]));
	}

	private void write(Path validationFolder, Path project, String packageName, Path output) throws IOException {
		Map<String, Map<String, String>> own = read(folder);
		Map<String, Map<String, String>> validation = Files.isDirectory(validationFolder) ? read(validationFolder) : Map.of();
		Map<String, String> ownEnglish = own.getOrDefault("en", Map.of());
		if (!own.containsKey("en")) {
			problems.add("en.json is missing");
		}
		Set<String> validationCodes = validation.values().stream().flatMap(messages -> messages.keySet().stream())
				.collect(Collectors.toSet());
		Map<String, String> english = new LinkedHashMap<>(validation.getOrDefault("en", Map.of()));
		english.putAll(ownEnglish);

		own.forEach((tag, messages) -> messages.forEach((code, text) ->
				check(tag, code, text, english, validationCodes)));
		failOnProblems();
		List<Message> accessors = ownEnglish.entrySet().stream().filter(message -> !URI.matcher(message.getKey()).matches())
				.map(message -> new Message(message.getKey(), message.getValue(), parameters(message.getValue()))).toList();
		String java = java(packageName, accessors, own.keySet());
		failOnProblems();

		warnAboutGaps(own, ownEnglish.keySet());
		List<String> unused = unused(ownEnglish.keySet().stream().filter(code -> !validationCodes.contains(code)).toList(), project);
		if (!unused.isEmpty()) {
			warn("en.json: no source uses " + String.join(", ", unused));
		}

		Path file = output.resolve(packageName.replace('.', '/')).resolve("Msg.java");
		if (Files.exists(file) && Files.readString(file).equals(java)) {
			return; // unchanged: nothing to compile again
		}
		Files.createDirectories(file.getParent());
		Files.writeString(file, java);
	}

	private Map<String, Map<String, String>> read(Path messageFolder) throws IOException {
		Map<String, Map<String, String>> byTag = new TreeMap<>();
		List<Path> files;
		try (Stream<Path> all = Files.list(messageFolder)) {
			files = all.filter(file -> file.toString().endsWith(".json")).sorted().toList();
		}
		for (Path file : files) {
			String tag = file.getFileName().toString().replaceFirst("\\.json$", "");
			try {
				String canonical = new Locale.Builder().setLanguageTag(tag).build().toLanguageTag();
				if (!canonical.equals(tag)) {
					problems.add(file + ": the file must be named " + canonical + ".json");
				}
				byTag.put(tag, FlatJson.read(file));
			} catch (IllformedLocaleException e) {
				problems.add(file + ": the name is not a language tag");
			} catch (IllegalArgumentException e) {
				problems.add(e.getMessage());
			}
		}
		return byTag;
	}

	private void check(String tag, String code, String text, Map<String, String> english, Set<String> validationCodes) {
		try {
			Set<String> extra = new TreeSet<>(parameters(text).keySet());
			if (!english.containsKey(code)) {
				if (!validationCodes.contains(code)) {
					throw new IllegalArgumentException("unknown Message code, en.json lacks it");
				}
			} else if (!tag.equals("en")) {
				extra.removeAll(MessageFormat2.parameters(english.get(code)).keySet());
				if (!extra.isEmpty()) {
					throw new IllegalArgumentException("the English message has no parameter " + String.join(", ", extra));
				}
			}
		} catch (IllegalArgumentException e) {
			problems.add(tag + ".json: " + code + ": " + e.getMessage());
		}
	}

	private void failOnProblems() {
		if (!problems.isEmpty()) {
			throw new IllegalStateException("Message catalogs in " + folder + ":\n- " + String.join("\n- ", problems));
		}
	}

	/** By name, so that rewording a message changes no signature. Throws for a message that can't be formatted. */
	private static Map<String, Kind> parameters(String message) {
		MessageFormat2.functionCalls(message).forEach(JavaMessagesWriter::check);
		Map<String, Kind> parameters = new TreeMap<>();
		MessageFormat2.parameters(message).forEach((name, functions) -> {
			if (!PARAMETER_NAME.matcher(name).matches()) {
				throw new IllegalArgumentException("$" + name + " can't be a name in Java: only letters, digits, _ . and -");
			}
			parameters.put(name, kind(name, functions));
		});
		return parameters;
	}

	private static Kind kind(String name, Set<String> functions) {
		boolean number = functions.contains("number") || functions.contains("integer");
		boolean isoString = functions.contains("time") || functions.contains("duration");
		if (number && isoString) {
			throw new IllegalArgumentException("$" + name + " is used as a number and as a time or duration");
		}
		return number ? Kind.NUMBER : isoString ? Kind.ISO_STRING : Kind.TEXT_OR_NUMBER;
	}

	private static void check(MessageFormat2.FunctionCall call) {
		Map<String, Set<String>> options = FUNCTIONS.get(call.name());
		if (options == null) {
			throw new IllegalArgumentException("no function :" + call.name() + ", only " + FUNCTIONS.keySet());
		}
		call.options().forEach((name, value) -> {
			if (!options.getOrDefault(name, Set.of()).contains(value)) {
				throw new IllegalArgumentException(":" + call.name() + " has no option " + name + "=" + value + ", only " + options);
			}
		});
	}

	private static void warnAboutGaps(Map<String, Map<String, String>> own, Collection<String> codes) {
		own.forEach((tag, messages) -> {
			// A region adds to its language: pt-BR needs only what differs from pt.
			Set<String> base = own.getOrDefault(tag.replaceFirst("-.*", ""), Map.of()).keySet();
			List<String> missing = codes.stream().filter(code -> !messages.containsKey(code) && !base.contains(code)).toList();
			if (!missing.isEmpty()) {
				warn(tag + ".json lacks " + String.join(", ", missing) + ": shown in English");
			}
		});
	}

	private static void warn(String warning) {
		System.out.println("[WARNING] " + warning);
	}

	/**
	 * The codes that no source uses, by their method or as a quoted string. A Problem type is a code too, an absolute URI
	 * that the server builds from a base and a slug: it is used if a source has its last path segment, the slug.
	 */
	private static List<String> unused(List<String> codes, Path project) throws IOException {
		StringBuilder sources = new StringBuilder();
		Files.walkFileTree(project, EnumSet.noneOf(java.nio.file.FileVisitOption.class), Integer.MAX_VALUE, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
				boolean skipped = !directory.equals(project) && NOT_SEARCHED.contains(directory.getFileName().toString());
				return skipped ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
				if (SOURCES.matcher(file.toString()).matches()) {
					sources.append(Files.readString(file)).append('\n');
				}
				return FileVisitResult.CONTINUE;
			}
		});
		return codes.stream().filter(code -> {
			boolean uri = URI.matcher(code).matches();
			if (sources.indexOf("\"" + (uri ? code.substring(code.lastIndexOf('/') + 1) : code) + "\"") >= 0) {
				return false;
			}
			String method = uri ? null : Pattern.quote(identifier(code));
			return uri || !Pattern.compile("\\b" + method + "\\s*\\(|::\\s*" + method + "\\b").matcher(sources).find();
		}).toList();
	}

	private String java(String packageName, List<Message> messages, Set<String> tags) {
		StringBuilder methods = new StringBuilder();
		Map<String, String> codes = new LinkedHashMap<>();
		Map<String, Set<Kind>> kinds = new TreeMap<>();
		for (Message message : messages) {
			String method = identifier(message.code());
			if (!SourceVersion.isIdentifier(method)) {
				problems.add("en.json: " + message.code() + ": " + method + " can't be a method's name in Java");
			}
			String other = codes.putIfAbsent(method, message.code());
			if (other != null) {
				problems.add("en.json: " + other + " and " + message.code() + " give the same method " + method);
			}
			message.parameters().forEach((name, kind) -> kinds.computeIfAbsent(name, n -> EnumSet.noneOf(Kind.class)).add(kind));
			methods.append(method(method, message));
		}
		Map<String, String> typeNames = new TreeMap<>(String.CASE_INSENSITIVE_ORDER); // two class files may share a name's case
		StringBuilder factories = new StringBuilder();
		kinds.forEach((name, all) -> {
			String other = typeNames.putIfAbsent(type(name), name);
			if (other != null) {
				problems.add("en.json: the parameters " + other + " and " + name + " give the same type " + type(name));
			}
			factories.append(factories(name, all));
		});
		String languages = Stream.concat(Stream.of("en"), tags.stream().filter(tag -> !tag.equals("en")))
				.map(FlatJson::quote).collect(Collectors.joining(", "));
		return """
				package %s;

				import io.github.svene.tta.i18n.runtime.Languages;
				import io.github.svene.tta.i18n.runtime.Texts;

				/**
				 * The texts of en.json, each in the User's language. A parameter is given by its name:
				 * {@code Msg.greeting(Msg.name("Miller"))}. Generated by tta-i18n: do not edit.
				 */
				public final class Msg {

					/** The languages with a Message catalog, English first. */
					public static final Languages LANGUAGES = Languages.of(%s);

					private Msg() {
					}
				%s%s}
				""".formatted(packageName, languages, methods, factories);
	}

	private static String method(String method, Message message) {
		String signature = message.parameters().entrySet().stream()
				.map(parameter -> type(parameter.getKey()) + "<" + parameter.getValue().typeArgument + "> " + identifier(parameter.getKey()))
				.collect(Collectors.joining(", "));
		String arguments = message.parameters().keySet().stream()
				.map(name -> ", " + FlatJson.quote(name) + ", " + identifier(name) + ".value").collect(Collectors.joining());
		// In a comment, javac would still read \\u as an escape
		String comment = message.text().replaceAll("\\s+", " ").replace("\\", "\\\\");
		return """

					// %s
					public static String %s(%s) {
						return Texts.text(%s%s);
					}
				""".formatted(comment, method, signature, FlatJson.quote(message.code()), arguments);
	}

	/** The type is no record: a project may require of the records in its HTTP modules that they are registered for reflection. */
	private static String factories(String name, Set<Kind> kinds) {
		List<String> valueTypes = kinds.contains(Kind.TEXT_OR_NUMBER) ? List.of("String", "Number")
				: kinds.stream().map(kind -> kind.typeArgument).toList();
		String type = type(name);
		return valueTypes.stream().map(valueType -> """

					public static %s<%s> %s(%s value) {
						return new %s<>(value);
					}
				""".formatted(type, valueType, identifier(name), valueType, type)).collect(Collectors.joining())
				+ """

					/** The parameter {@code %s}. */
					public static final class %s<T> {

						private final T value;

						private %s(T value) {
							this.value = value;
						}
					}
				""".formatted(name, type, type);
	}

	/** The suffix keeps a parameter such as {@code number} from hiding {@code java.lang.Number}. */
	private static String type(String parameter) {
		return capitalized(camelCase(parameter)) + "Arg";
	}

	/** {@code reservation.form.name} as {@code reservationFormName}; {@code class} as {@code class_}. */
	private static String identifier(String name) {
		String camelCase = camelCase(name);
		return SourceVersion.isKeyword(camelCase) || OBJECT_METHODS.contains(camelCase) ? camelCase + "_" : camelCase;
	}

	private static String camelCase(String name) {
		String[] parts = name.split("[.-]");
		return parts.length == 0 ? "" : parts[0] + Stream.of(parts).skip(1).map(JavaMessagesWriter::capitalized).collect(Collectors.joining());
	}

	private static String capitalized(String word) {
		return word.isEmpty() ? "" : word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1);
	}
}
