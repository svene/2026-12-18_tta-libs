package io.github.svene.tta.it;

import io.github.svene.tta.validation.DomainValue;
import io.github.svene.tta.validation.TextForm;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** The shape a tta project's Domain value has. */
@DomainValue
public record Reservation(@NotBlank String name, @Positive int persons) implements ParsedReservation {

	public Reservation {
		ReservationConstraints.requireValid(name, persons);
	}

	@TextForm
	private Reservation(@NotBlank String name,
	                    @NotBlank @Pattern(regexp = "\\s*([+-]?\\d{1,9}\\s*)?", message = "must be a number") String persons) {
		this(name, Integer.parseInt(persons.trim()));
	}

	public static ParsedReservation parse(String name, int persons) {
		return ReservationConstraints.parse(name, persons);
	}

	public static ParsedReservation parse(String name, String persons) {
		return ReservationConstraints.parse(name, persons);
	}
}
