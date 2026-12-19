package io.github.svene.tta.validation;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.metadata.ConstraintDescriptor;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * A constraint's message as data, for a UI that translates it: the validation library's own message key and the
 * constraint's attributes. {@link FieldViolation#of} takes both from here, and so does a form's view model, which
 * needs them without a violation, so the browser's message for a constraint is the server's.
 *
 * <p>Parameters are typed, never formatted: each is a {@code Number}, {@code Boolean}, {@code String} or a
 * {@code List} of these, so any JSON library writes them, in a native image too. An enum constant is its name, a class
 * its name.
 *
 * @param code   the message key without its braces, e.g. {@code jakarta.validation.constraints.Max.message}
 * @param params the parameters by name, e.g. {@code value: 2000}; unmodifiable, sorted by name
 */
public record MessageCode(String code, Map<String, Object> params) {

	/** A message that is one key and nothing else; any other text has no code. */
	private static final Pattern KEY = Pattern.compile("\\{([^{}]+)}");

	private static final Set<String> NO_PARAMETERS = Set.of("message", "groups", "payload");

	/*
	 * Hibernate Validator's English messages for these use the Expression Language, so they need a parameter that is no
	 * attribute. By name: Hibernate Validator is no dependency of this library.
	 */
	private static final Set<String> WITH_VALIDATED_VALUE = Set.of(
		"org.hibernate.validator.constraints.LuhnCheck",
		"org.hibernate.validator.constraints.Mod10Check",
		"org.hibernate.validator.constraints.Mod11Check");
	private static final Set<String> WITH_DURATION = Set.of(
		"org.hibernate.validator.constraints.time.DurationMin",
		"org.hibernate.validator.constraints.time.DurationMax");

	/** The parameters are copied, so a message code never changes. */
	public MessageCode {
		params = Collections.unmodifiableMap(new TreeMap<>(params));
	}

	/**
	 * The code and parameters of a constraint, without a violation. {@code DurationMin} and {@code DurationMax} have the
	 * parameter {@code duration} (ISO 8601) next to their unit attributes. The {@code validatedValue} of
	 * {@code LuhnCheck}, {@code Mod10Check} and {@code Mod11Check} is missing: only a violation has one.
	 *
	 * @param constraint the constraint, e.g. from {@link ConstructorValidation#describe}
	 * @return empty if the message is written out in the annotation, such as {@code "must be a number"}
	 */
	public static Optional<MessageCode> of(ConstraintDescriptor<?> constraint) {
		return code(constraint.getMessageTemplate()).map(code -> new MessageCode(code, params(constraint)));
	}

	/** Like {@link #of(ConstraintDescriptor)}, with the violation's own message and {@code validatedValue}. */
	static Optional<MessageCode> of(ConstraintViolation<?> violation) {
		ConstraintDescriptor<?> constraint = violation.getConstraintDescriptor();
		return code(violation.getMessageTemplate()).map(code -> {
			Map<String, Object> params = params(constraint);
			if (WITH_VALIDATED_VALUE.contains(type(constraint))) {
				params.put("validatedValue", data(violation.getInvalidValue()));
			}
			return new MessageCode(code, params);
		});
	}

	private static Optional<String> code(String messageTemplate) {
		Matcher key = KEY.matcher(messageTemplate);
		return key.matches() ? Optional.of(key.group(1)) : Optional.empty();
	}

	private static Map<String, Object> params(ConstraintDescriptor<?> constraint) {
		Map<String, Object> params = new TreeMap<>();
		constraint.getAttributes().forEach((name, value) -> {
			if (!NO_PARAMETERS.contains(name)) {
				params.put(name, data(value));
			}
		});
		if (WITH_DURATION.contains(type(constraint))) {
			params.put("duration", duration(constraint.getAttributes()));
		}
		return params;
	}

	private static String type(ConstraintDescriptor<?> constraint) {
		return constraint.getAnnotation().annotationType().getName();
	}

	/** An attribute's value as plain JSON data. */
	private static Object data(Object value) {
		return switch (value) {
			case Number number -> number;
			case Boolean bool -> bool;
			case Enum<?> constant -> constant.name();
			case Class<?> type -> type.getName();
			case Object array when array.getClass().isArray() ->
				IntStream.range(0, Array.getLength(array)).mapToObj(i -> data(Array.get(array, i))).toList();
			default -> value.toString();
		};
	}

	/**
	 * The unit attributes as one ISO 8601 duration. The units stay as they were written, as in Hibernate Validator's text:
	 * {@code days = 2} is {@code P2D}, which {@link java.time.Duration} would write as {@code PT48H}.
	 */
	private static String duration(Map<String, Object> attributes) {
		BigDecimal seconds = unit(attributes, "seconds")
			.add(unit(attributes, "millis").movePointLeft(3))
			.add(unit(attributes, "nanos").movePointLeft(9));
		String date = component(unit(attributes, "days"), 'D');
		String time = component(unit(attributes, "hours"), 'H') + component(unit(attributes, "minutes"), 'M')
			+ component(seconds, 'S');
		if (date.isEmpty() && time.isEmpty()) {
			return "PT0S";
		}
		return "P" + date + (time.isEmpty() ? "" : "T" + time);
	}

	private static BigDecimal unit(Map<String, Object> attributes, String name) {
		return BigDecimal.valueOf(((Number) attributes.get(name)).longValue());
	}

	private static String component(BigDecimal amount, char designator) {
		return amount.signum() == 0 ? "" : amount.stripTrailingZeros().toPlainString() + designator;
	}
}
