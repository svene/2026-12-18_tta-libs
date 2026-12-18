package io.github.svene.tta.it;

import io.github.svene.tta.validation.DomainValue;
import io.github.svene.tta.validation.TextForm;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Every kind of conversion; package-private, so its generated types are too. */
@DomainValue
record Everything(@Size(max = 5) String text, int i, long l, Integer boxedI, Long boxedL, boolean b, Boolean boxedB,
                  BigDecimal amount, LocalDate date, LocalDateTime at, Color color, Slug slug, Code code,
                  Duration duration) implements ParsedEverything {

	Everything {
		EverythingConstraints.requireValid(text, i, l, boxedI, boxedL, b, boxedB, amount, date, at, color, slug, code,
			duration);
	}

	@TextForm
	private Everything(String text, @NotNull String i, @NotNull String l, String boxedI, String boxedL, String b,
	                   String boxedB, String amount, String date, String at, String color, String slug, String code,
	                   String duration) {
		this(text, Integer.parseInt(i), 0, null, null, false, null, null, null, null, null, null, null, null);
	}

	static ParsedEverything parse(String text, String i, String l, String boxedI, String boxedL, String b, String boxedB,
	                              String amount, String date, String at, String color, String slug, String code,
	                              String duration) {
		return EverythingConstraints.parse(text, i, l, boxedI, boxedL, b, boxedB, amount, date, at, color, slug, code,
			duration);
	}
}
