package io.github.svene.tta.it;

import io.github.svene.tta.validation.FieldViolation;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EverythingTest {

	@Test
	void convertsEveryKindOfComponent() {
		ParsedEverything parsed = Everything.parse(" kept", " 1 ", "2", "3", "4", "true", "TRUE", "1.50", "2026-12-18",
			"2026-12-18T10:15", "GREEN", "Hello", "abc", "PT5M");

		assertThat(parsed).isEqualTo(new Everything(" kept", 1, 2L, 3, 4L, true, true, new BigDecimal("1.50"),
			LocalDate.of(2026, 12, 18), LocalDateTime.of(2026, 12, 18, 10, 15), Color.GREEN, new Slug("hello"),
			new Code("ABC"), Duration.ofMinutes(5)));
	}

	@Test
	void blankTextOfAReferenceTypeBecomesNull() {
		ParsedEverything parsed = Everything.parse(null, "1", "2", " ", null, "false", "", " ", "", null, " ", "", null, " ");

		assertThat(parsed).isEqualTo(new Everything(null, 1, 2L, null, null, false, null, null, null, null, null, null,
			null, null));
	}

	@Test
	void textConstraintsReportNullForAPrimitive() {
		ParsedEverything parsed = Everything.parse(null, null, null, null, null, "false", null, null, null, null, null,
			null, null, null);

		assertThat(FieldViolation.of(((ParsedEverything.Invalid) parsed).violations())).containsExactly(
			new FieldViolation(List.of("i"), "must not be null",
				"jakarta.validation.constraints.NotNull.message", Map.of()),
			new FieldViolation(List.of("l"), "must not be null",
				"jakarta.validation.constraints.NotNull.message", Map.of()));
	}

	@Test
	void componentConstraintsStillApplyToAString() {
		ParsedEverything parsed = Everything.parse("too long", "1", "2", null, null, "false", null, null, null, null,
			null, null, null, null);

		assertThat(FieldViolation.of(((ParsedEverything.Invalid) parsed).violations())).containsExactly(
			new FieldViolation(List.of("text"), "size must be between 0 and 5",
				"jakarta.validation.constraints.Size.message", Map.of("min", 0, "max", 5)));
	}

	@Test
	void generatedTypesOfAPackagePrivateRecordArePackagePrivate() {
		assertThat(Modifier.isPublic(ParsedEverything.class.getModifiers())).isFalse();
		assertThat(Modifier.isPublic(ParsedReservation.class.getModifiers())).isTrue();
		assertThat(Modifier.isPublic(ReservationConstraints.class.getModifiers())).isFalse();
		assertThat(ParsedReservation.class.isSealed()).isTrue();
	}
}
