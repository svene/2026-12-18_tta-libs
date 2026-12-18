package io.github.svene.tta.it;

import io.github.svene.tta.validation.DomainValue;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * Names the generated code must not trip over: a component called {@code violations}, a type-use annotation on a type
 * argument, and a component whose type is called like a type the generated code uses.
 */
@DomainValue
public record Tricky(@NotEmpty List<@NotNull String> violations, Set set) implements ParsedTricky {

	/** Named like {@code java.util.Set}. */
	public record Set(int size) {
	}

	public Tricky {
		TrickyConstraints.requireValid(violations, set);
	}

	public static ParsedTricky parse(List<String> violations, Set set) {
		return TrickyConstraints.parse(violations, set);
	}
}
