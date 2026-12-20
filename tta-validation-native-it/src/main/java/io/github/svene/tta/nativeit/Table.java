package io.github.svene.tta.nativeit;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;

/**
 * One constraint for each kind of message: a plain one, one with an expression ({@code ${...}}), and one of the
 * project's own, which also has a German text.
 */
public record Table(@NotBlank String name, @DecimalMax("9.50") BigDecimal price,
                    @Max(value = 2, message = "{tta.it.Seats.message}") int seats) {
}
