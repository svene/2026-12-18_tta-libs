package io.github.svene.tta.validation;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ElementKind;
import jakarta.validation.Path;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * One violation of a {@code parse()} as the boundaries report it: the path to the offending value from the input's
 * root (e.g. {@code [persons]} for {@code Reservation.persons}, {@code [items, 1, quantity]} for an item of a list)
 * and its message. Every receiver maps its {@code Invalid} through {@link #of}, so all boundaries name values the same
 * way and in the same order: forms and the Kafka log use the {@link #field()}, the JSON API the whole path as a JSON
 * Pointer.
 *
 * @param path    the names from the input's root to the offending value; empty for the whole input
 * @param message the violation's message
 */
public record FieldViolation(List<String> path, String message) {

	private static final Comparator<FieldViolation> ORDER =
		Comparator.comparing((FieldViolation v) -> String.join("/", v.path()))
			.thenComparing(FieldViolation::message);

	/** The path is copied, so a violation never changes. */
	public FieldViolation {
		path = List.copyOf(path);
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
			.map(v -> new FieldViolation(prefixed(List.of(list, String.valueOf(index)), v.path()), v.message()))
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

	private static FieldViolation of(ConstraintViolation<?> violation) {
		List<String> path = new ArrayList<>();
		for (Path.Node node : violation.getPropertyPath()) {
			if (node.getKind() == ElementKind.CONSTRUCTOR || node.getKind() == ElementKind.METHOD) {
				continue;
			}
			path.add(node.getName());
		}
		return new FieldViolation(path, violation.getMessage());
	}

	private static List<String> prefixed(List<String> prefix, List<String> path) {
		return Stream.concat(prefix.stream(), path.stream()).toList();
	}
}
