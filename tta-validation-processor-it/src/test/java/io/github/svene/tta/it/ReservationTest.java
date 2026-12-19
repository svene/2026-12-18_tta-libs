package io.github.svene.tta.it;

import io.github.svene.tta.validation.FieldViolation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReservationTest {

	@Test
	void validTypedInputParsesToTheRecord() {
		assertThat(Reservation.parse("Ada", 2)).isEqualTo(new Reservation("Ada", 2));
	}

	@Test
	void invalidTypedInputIsInvalidWithEveryViolation() {
		ParsedReservation parsed = Reservation.parse(" ", 0);

		assertThat(parsed).isInstanceOf(ParsedReservation.Invalid.class);
		assertThat(FieldViolation.of(((ParsedReservation.Invalid) parsed).violations())).containsExactly(
			new FieldViolation(List.of("name"), "must not be blank",
				"jakarta.validation.constraints.NotBlank.message", Map.of()),
			new FieldViolation(List.of("persons"), "must be greater than 0",
				"jakarta.validation.constraints.Positive.message", Map.of()));
	}

	@Test
	void validTextIsConvertedAndTrimmed() {
		assertThat(Reservation.parse("Ada", " 3 ")).isEqualTo(new Reservation("Ada", 3));
	}

	@Test
	void textConstraintsComeFirst() {
		ParsedReservation parsed = Reservation.parse("Ada", "three");

		assertThat(violations(parsed)).containsExactly(new FieldViolation(List.of("persons"), "must be a number"));
	}

	@Test
	void blankTextIsReportedOnlyAsBlank() {
		assertThat(violations(Reservation.parse("Ada", " "))).containsExactly(
			new FieldViolation(List.of("persons"), "must not be blank",
				"jakarta.validation.constraints.NotBlank.message", Map.of()));
	}

	@Test
	void convertedTextMustMeetTheComponentsConstraints() {
		assertThat(violations(Reservation.parse("Ada", "0"))).containsExactly(
			new FieldViolation(List.of("persons"), "must be greater than 0",
				"jakarta.validation.constraints.Positive.message", Map.of()));
	}

	@Test
	void theCanonicalConstructorRejectsInvalidData() {
		assertThatThrownBy(() -> new Reservation("", -1))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("name: must not be blank; persons: must be greater than 0");
	}

	@Test
	void switchesOverTheSealedResult() {
		String outcome = switch (Reservation.parse("Ada", 2)) {
			case Reservation r -> "ok " + r.persons();
			case ParsedReservation.Invalid i -> "invalid";
		};
		assertThat(outcome).isEqualTo("ok 2");
	}

	@Test
	void invalidKeepsAnUnmodifiableCopy() {
		var parsed = (ParsedReservation.Invalid) Reservation.parse("", 1);
		assertThatThrownBy(() -> parsed.violations().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	private static List<FieldViolation> violations(ParsedReservation parsed) {
		assertThat(parsed).isInstanceOf(ParsedReservation.Invalid.class);
		return FieldViolation.of(((ParsedReservation.Invalid) parsed).violations());
	}
}
