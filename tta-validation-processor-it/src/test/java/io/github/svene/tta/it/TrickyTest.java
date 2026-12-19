package io.github.svene.tta.it;

import io.github.svene.tta.validation.FieldViolation;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TrickyTest {

	@Test
	void aComponentNamedViolationsAndATypeNamedSet() {
		assertThat(Tricky.parse(List.of("a"), new Tricky.Set(1))).isEqualTo(new Tricky(List.of("a"), new Tricky.Set(1)));
	}

	@Test
	void aComponentNamedViolationsKeepsItsConstraints() {
		ParsedTricky parsed = Tricky.parse(List.of(), new Tricky.Set(1));

		assertThat(FieldViolation.of(((ParsedTricky.Invalid) parsed).violations())).containsExactly(
			new FieldViolation(List.of("violations"), "must not be empty",
				"jakarta.validation.constraints.NotEmpty.message", Map.of()));
	}

	/**
	 * Documents a javac limitation, not one of the processor: javac writes a type-use annotation on a type argument of
	 * a record component to the compact constructor as a FIELD annotation, so Bean Validation does not see it on the
	 * parameter. Should javac fix it, this test fails: then container element constraints work, and the README can
	 * say so.
	 */
	@Test
	void javacDropsConstraintsOnTypeArgumentsFromTheConstructor() {
		assertThat(Tricky.parse(Arrays.asList("a", null), new Tricky.Set(1))).isInstanceOf(Tricky.class);
	}
}
