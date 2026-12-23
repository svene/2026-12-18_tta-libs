package io.github.svene.tta.i18n.runtime;

import com.ibm.icu.message2.MessageFormatter;
import com.ibm.icu.text.DateFormat;

import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Translates with one Message catalog, into plain text, never HTML. The templates use it through {@link Texts}.
 * <p>
 * ICU4J parses the messages and picks the variant; {@link MessageFunctions} formats the values. The texts are those the
 * TypeScript library {@code messageformat} gives on Node: {@code TranslatorTest} compares them.
 */
final class Translator {

	/** Every name after a $: the message's parameters, and maybe a variable of its own or plain text, which do no harm. */
	private static final Pattern PARAMETER = Pattern.compile("\\$([\\w.+-]+)");

	private record Message(MessageFormatter formatter, Set<String> parameters) {
	}

	private final Map<String, String> messages;
	private final Locale locale;
	/** Parsing costs more than formatting, and a page shows few of the messages: each is parsed when first used. */
	private final Map<String, Message> parsed = new ConcurrentHashMap<>();

	/**
	 * @param messages  the catalog: Message code to message in MessageFormat 2
	 * @param formatTag the language, with its region, that formats numbers, dates and the messages' parameters
	 */
	Translator(Map<String, String> messages, String formatTag) {
		this.messages = messages;
		this.locale = Locale.forLanguageTag(formatTag);
	}

	/** The text of a code; without a message for it {@code english}, and the code if that is null. */
	String translate(String code, Map<String, ?> params, String english) {
		String source = messages.get(code);
		if (source == null) return english != null ? english : code;
		Message message = parsed.computeIfAbsent(code, _ -> parse(source));
		Map<String, Object> values = new HashMap<>();
		for (String name : message.parameters()) {
			values.put(name, new MessageFunctions.Parameter(code, name, params.containsKey(name), params.get(name)));
		}
		return message.formatter().formatToString(values);
	}

	private Message parse(String source) {
		return new Message(
			// Isolation would wrap each parameter in invisible characters, which searching and tests trip over.
			MessageFormatter.builder().setLocale(locale).setPattern(MessageFunctions.withOwnFunctions(source)).setFunctionRegistry(MessageFunctions.REGISTRY)
				.setBidiIsolation(MessageFormatter.BidiIsolation.NONE).build(),
			PARAMETER.matcher(source).results().map((MatchResult match) -> match.group(1)).collect(Collectors.toUnmodifiableSet()));
	}

	/** {@code 1234} as "1,234". */
	String formatNumber(Number n) {
		return MessageFunctions.numbers(locale, 3).format(n).toString();
	}

	/** An ISO 8601 instant as a date, "12/23/2026", in the time zone of the process. */
	String formatDate(String iso) {
		return MessageFunctions.inServerZone(DateFormat.getInstanceForSkeleton("yMd", locale)).format(Date.from(MessageFunctions.instant(iso)));
	}

	/** An ISO 8601 instant as a time of day, "7:04:12 PM", in the time zone of the process. */
	String formatTime(String iso) {
		return MessageFunctions.withPlainSpaces(
			MessageFunctions.inServerZone(DateFormat.getTimeInstance(DateFormat.MEDIUM, locale)).format(Date.from(MessageFunctions.instant(iso))));
	}
}
