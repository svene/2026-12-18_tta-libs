package io.github.svene.tta.i18n.runtime;

import com.ibm.icu.message2.FormattedPlaceholder;
import com.ibm.icu.message2.Function;
import com.ibm.icu.message2.FunctionFactory;
import com.ibm.icu.message2.MFFunctionRegistry;
import com.ibm.icu.message2.PlainStringFormattedValue;
import com.ibm.icu.number.FormattedNumber;
import com.ibm.icu.number.LocalizedNumberFormatter;
import com.ibm.icu.number.NumberFormatter;
import com.ibm.icu.number.Precision;
import com.ibm.icu.text.DateFormat;
import com.ibm.icu.text.ListFormatter;
import com.ibm.icu.text.PluralRules;
import com.ibm.icu.util.MeasureUnit;
import org.jboss.logging.Logger;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The functions a message may use: {@code :integer}, {@code :number}, {@code :string}, {@code :time} and
 * {@code :duration}, which MessageFormat 2 does not have. A build with a message that uses another one, or an option
 * not named here, fails ({@code JavaMessagesWriter} of tta-i18n).
 * <p>
 * ICU4J has all but {@code :duration} itself. These replace them, since ICU4J's do not take the data a view model
 * and problem details carry (an instant in ISO 8601, a list, a boolean) and throw when a parameter is missing. A value
 * that does not fit, or is missing, gives {@code {$name}} and a warning: a text never breaks the page.
 */
final class MessageFunctions {

	private static final Logger LOG = Logger.getLogger(MessageFunctions.class);

	/** ICU4J prefers its own functions to registered ones of the same name, so these get another name. */
	private static final String PREFIX = "own:";
	/** A function's colon: in braces, after the operand if there is one. */
	private static final Pattern FUNCTION = Pattern.compile("((?<!\\\\)\\{\\s*(?:\\$[^\\s{}]+\\s+|\\|(?:[^|\\\\]|\\\\.)*\\|\\s+)?):(?=\\w)");

	static final MFFunctionRegistry REGISTRY = MFFunctionRegistry.builder()
		.setFunction(PREFIX + "integer", (locale, options) -> new Numbers(locale, 0))
		.setFunction(PREFIX + "number", (locale, options) -> new Numbers(locale, 3))
		.setFunction(PREFIX + "string", (locale, options) -> new Strings())
		.setFunction(PREFIX + "time", MessageFunctions::time)
		.setFunction(PREFIX + "duration", MessageFunctions::duration)
		.setFunction("parameter", (locale, options) -> new Unannotated(locale))
		.setDefaultFunctionNameForType(Parameter.class, "parameter")
		.build();

	private MessageFunctions() {
	}

	/** The message with these functions in place of ICU4J's. */
	static String withOwnFunctions(String message) {
		return FUNCTION.matcher(message).replaceAll("$1:" + PREFIX);
	}

	/** A message's parameter with its name, for the text that stands for a value that does not fit. */
	record Parameter(String code, String name, boolean given, Object value) {
	}

	/** What the functions share: the parameter behind ICU4J's operand, and the text in place of a value that does not fit. */
	private abstract static class ParameterFunction implements Function {

		/** The text of the value; an IllegalArgumentException or DateTimeException says that it does not fit. */
		abstract String text(Object value);

		@Override
		public FormattedPlaceholder format(Object operand, Map<String, Object> options) {
			Parameter parameter = parameter(operand);
			String text;
			try {
				if (!parameter.given()) throw new IllegalArgumentException("missing");
				text = text(parameter.value());
			} catch (IllegalArgumentException | DateTimeException e) {
				LOG.warnf("MESSAGE_PARAMETER_INVALID code=%s parameter=%s cause=%s", parameter.code(), parameter.name(), e.getMessage());
				text = "{$" + parameter.name() + "}";
			}
			return new FormattedPlaceholder(parameter, new PlainStringFormattedValue(text));
		}

		@Override
		public String formatToString(Object operand, Map<String, Object> options) {
			return format(operand, options).toString();
		}

		/** A variable that {@code .input} declares arrives as the placeholder that made of it. */
		static Parameter parameter(Object operand) {
			return switch (operand) {
				case Parameter parameter -> parameter;
				case FormattedPlaceholder placeholder -> parameter(placeholder.getInput());
				case null, default -> new Parameter("?", "?", operand != null, operand);
			};
		}
	}

	private static final class Numbers extends ParameterFunction {

		private final Locale locale;
		private final LocalizedNumberFormatter formatter;

		Numbers(Locale locale, int maxFractionDigits) {
			this.locale = locale;
			this.formatter = numbers(locale, maxFractionDigits);
		}

		@Override
		String text(Object value) {
			return formatter.format(number(value)).toString();
		}

		/** The key that is the number itself, else the one of its plural category: {@code one}. */
		@Override
		public List<String> matches(Object operand, List<String> keys, Map<String, Object> options) {
			Parameter parameter = parameter(operand);
			FormattedNumber number;
			try {
				number = formatter.format(number(parameter.value()));
			} catch (IllegalArgumentException e) {
				return List.of();
			}
			String exact = number.toBigDecimal().stripTrailingZeros().toPlainString();
			String category = PluralRules.forLocale(locale).select(number);
			return List.of(exact, category).stream().filter(keys::contains).toList();
		}

		private static Number number(Object value) {
			return switch (value) {
				case Number number -> number;
				case String text -> new BigDecimal(text);
				case null, default -> throw new IllegalArgumentException("not a number: " + value);
			};
		}
	}

	private static final class Strings extends ParameterFunction {

		@Override
		String text(Object value) {
			return MessageFunctions.text(value);
		}

		@Override
		public List<String> matches(Object operand, List<String> keys, Map<String, Object> options) {
			Parameter parameter = parameter(operand);
			String key = parameter.given() ? Normalizer.normalize(text(parameter.value()), Normalizer.Form.NFC) : null;
			return keys.contains(key) ? List.of(key) : List.of();
		}
	}

	/** A parameter without a function, {@code {$max}}: a number as {@code :number}, anything else as its text. */
	private static final class Unannotated extends ParameterFunction {

		private final Numbers numbers;

		Unannotated(Locale locale) {
			this.numbers = new Numbers(locale, 3);
		}

		@Override
		String text(Object value) {
			return value instanceof Number ? numbers.text(value) : MessageFunctions.text(value);
		}
	}

	private static Function time(Locale locale, Map<String, Object> options) {
		String skeleton = switch (option(options, "precision", "minute")) {
			case "hour" -> "j";
			case "second" -> "jms";
			default -> "jm";
		};
		return new ParameterFunction() {
			@Override
			String text(Object value) {
				return withPlainSpaces(inServerZone(DateFormat.getInstanceForSkeleton(skeleton, locale)).format(Date.from(instant(value))));
			}
		};
	}

	private static Function duration(Locale locale, Map<String, Object> options) {
		var width = switch (option(options, "style", "short")) {
			case "long" -> DurationWidth.LONG;
			case "narrow" -> DurationWidth.NARROW;
			default -> DurationWidth.SHORT;
		};
		return new ParameterFunction() {
			@Override
			String text(Object value) {
				return durationText(String.valueOf(value), width, locale);
			}
		};
	}

	private static String option(Map<String, Object> options, String name, String otherwise) {
		return options.get(name) == null ? otherwise : options.get(name).toString();
	}

	static LocalizedNumberFormatter numbers(Locale locale, int maxFractionDigits) {
		return NumberFormatter.withLocale(locale).precision(Precision.maxFraction(maxFractionDigits)).roundingMode(RoundingMode.HALF_UP);
	}

	/**
	 * The format in the time zone of the process. ICU4J keeps the zone it saw first; in a native image, where Quarkus
	 * initializes classes during the build, that is the zone of the build.
	 */
	static DateFormat inServerZone(DateFormat format) {
		format.setTimeZone(com.ibm.icu.util.TimeZone.getTimeZone(java.util.TimeZone.getDefault().getID()));
		return format;
	}

	static Instant instant(Object value) {
		return value instanceof Instant instant ? instant : Instant.parse(String.valueOf(value));
	}

	/** Before AM and PM, CLDR has a narrow no-break space; browsers and Node write a plain one, and so does this. */
	static String withPlainSpaces(String time) {
		return time.replace('\u202f', ' ');
	}

	/** Lists as JavaScript writes them, {@code EUR,USD}. */
	private static String text(Object value) {
		return value instanceof List<?> list ? list.stream().map(MessageFunctions::text).collect(Collectors.joining(",")) : String.valueOf(value);
	}

	private enum DurationWidth {
		LONG(NumberFormatter.UnitWidth.FULL_NAME, ListFormatter.Width.WIDE),
		SHORT(NumberFormatter.UnitWidth.SHORT, ListFormatter.Width.SHORT),
		NARROW(NumberFormatter.UnitWidth.NARROW, ListFormatter.Width.NARROW);

		private final NumberFormatter.UnitWidth unit;
		private final ListFormatter.Width list;

		DurationWidth(NumberFormatter.UnitWidth unit, ListFormatter.Width list) {
			this.unit = unit;
			this.list = list;
		}
	}

	/** ISO 8601: whole units, and up to nine decimals of a second. */
	private static final Pattern DURATION = Pattern.compile("([+-]?)P(?=.)(?:(\\d+)Y)?(?:(\\d+)M)?(?:(\\d+)W)?(?:(\\d+)D)?"
		+ "(?:T(?=.)(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)(?:[.,](\\d{1,9}))?S)?)?");
	private static final List<MeasureUnit> UNITS = List.of(MeasureUnit.YEAR, MeasureUnit.MONTH, MeasureUnit.WEEK, MeasureUnit.DAY,
		MeasureUnit.HOUR, MeasureUnit.MINUTE, MeasureUnit.SECOND, MeasureUnit.MILLISECOND, MeasureUnit.MICROSECOND, MeasureUnit.NANOSECOND);

	/**
	 * {@code PT1H30M} as "1 hr, 30 min", as the browsers' {@code Intl.DurationFormat} writes it: units of zero are left
	 * out. Only a duration of zero, which would be an empty text there, is "0 sec".
	 */
	private static String durationText(String iso, DurationWidth width, Locale locale) {
		Matcher duration = DURATION.matcher(iso);
		if (!duration.matches()) throw new IllegalArgumentException("not an ISO 8601 duration: " + iso);
		List<Long> amounts = new ArrayList<>();
		for (int group = 2; group <= 8; group++) amounts.add(duration.group(group) == null ? 0 : Long.parseLong(duration.group(group)));
		String fraction = duration.group(9) == null ? "" : duration.group(9);
		String nanos = fraction + "0".repeat(9 - fraction.length());
		for (int digit = 0; digit < 9; digit += 3) amounts.add(Long.parseLong(nanos.substring(digit, digit + 3)));

		LocalizedNumberFormatter formatter = numbers(locale, 0).unitWidth(width.unit);
		List<String> parts = new ArrayList<>();
		for (int i = 0; i < amounts.size(); i++) {
			// Only the first part has the sign.
			long amount = duration.group(1).equals("-") && parts.isEmpty() ? -amounts.get(i) : amounts.get(i);
			if (amount != 0) parts.add(formatter.unit(UNITS.get(i)).format(amount).toString());
		}
		if (parts.isEmpty()) return formatter.unit(MeasureUnit.SECOND).format(0).toString();
		return ListFormatter.getInstance(locale, ListFormatter.Type.UNITS, width.list).format(parts);
	}
}
