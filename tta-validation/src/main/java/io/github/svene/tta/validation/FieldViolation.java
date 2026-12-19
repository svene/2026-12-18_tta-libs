package io.github.svene.tta.validation;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ElementKind;
import jakarta.validation.Path;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * One violation of a {@code parse()} as the boundaries report it: the path to the offending value from the input's
 * root (e.g. {@code [persons]} for {@code Reservation.persons}, {@code [items, 1, quantity]} for an item of a list)
 * and its message, in English and as a Message code with its parameters. Every receiver maps its {@code Invalid} through {@link #of}, so all boundaries name values the same
 * way and in the same order: forms and the Kafka log use the {@link #field()}, the JSON API the whole path as a JSON
 * Pointer.
 *
 * @param path    the names from the input's root to the offending value; empty for the whole input
 * @param message the violation's message, in English
 * @param code    the Message code, e.g. {@code jakarta.validation.constraints.Max.message}; null if the message is
 *                written out in the annotation
 * @param params  the code's parameters, as {@link MessageCode} describes them; empty without a code
 */
public record FieldViolation(List<String> path, String message, String code, Map<String, Object> params) {

	private static final Comparator<FieldViolation> ORDER =
		Comparator.comparing((FieldViolation v) -> String.join("/", v.path()))
			.thenComparing(FieldViolation::message);

	/** The path and the parameters are copied, so a violation never changes. */
	public FieldViolation {
		path = List.copyOf(path);
		params = Collections.unmodifiableMap(new TreeMap<>(params));
	}

	/**
	 * A violation without a Message code, e.g. one that a boundary finds itself.
	 *
	 * @param path    the names from the input's root to the offending value; empty for the whole input
	 * @param message the violation's message
	 */
	public FieldViolation(List<String> path, String message) {
		this(path, message, null, Map.of());
	}

	/**
	 * The violations sorted by path, then message, so the output is stable.
	 *
	 * @param violations the violations of a {@code parse()}
	 * @return one {@code FieldViolation} per violation, sorted
	 */
	public static List<FieldViolation> of(Set<? extends ConstraintViolation<?>> violations) {
		return violations.stream().map(FieldViolation::of).sorted(ORDER).toList();
	}

	/**
	 * The violations of the item at {@code index} of the list {@code list}, their paths prefixed with both.
	 *
	 * @param list       the name of the list, e.g. {@code items}
	 * @param index      the item's index in the list
	 * @param violations the item's own violations
	 * @return the violations with prefixed paths, sorted
	 */
	public static List<FieldViolation> ofItem(String list, int index, List<FieldViolation> violations) {
		return violations.stream()
			.map(v -> new FieldViolation(prefixed(List.of(list, String.valueOf(index)), v.path()), v.message(),
				v.code(), v.params()))
			.sorted(ORDER)
			.toList();
	}

	/**
	 * The last node of the path.
	 *
	 * @return e.g. {@code persons}; empty for the whole input
	 */
	public String field() {
		return path.isEmpty() ? "" : path.getLast();
	}

	/**
	 * The path and the English message only: boundaries log violations, and a log line has no use for the code.
	 *
	 * @return e.g. {@code FieldViolation[path=[persons], message=must be greater than 0]}
	 */
	@Override
	public String toString() {
		return "FieldViolation[path=" + path + ", message=" + message + "]";
	}

	private static FieldViolation of(ConstraintViolation<?> violation) {
		List<String> path = new ArrayList<>();
		for (Path.Node node : violation.getPropertyPath()) {
			if (node.getKind() == ElementKind.CONSTRUCTOR || node.getKind() == ElementKind.METHOD) {
				continue;
			}
			path.add(node.getName());
		}
		return MessageCode.of(violation)
			.map(m -> new FieldViolation(path, violation.getMessage(), m.code(), m.params()))
			.orElseGet(() -> new FieldViolation(path, violation.getMessage()));
	}

	private static List<String> prefixed(List<String> prefix, List<String> path) {
		return Stream.concat(prefix.stream(), path.stream()).toList();
	}
}
