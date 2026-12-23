package io.github.svene.tta.validation;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** On a German JVM the messages stay English, also the project's own with a {@code ValidationMessages_de.properties}. */
class EnglishMessagesTest {

	record Table(@NotBlank String name, @DecimalMax("9.50") BigDecimal price,
	             @Pattern(regexp = "[02468]", message = "{tta.test.Seats.message}") String seats) {
	}

	private static final Constructor<Table> CANONICAL =
		ConstructorValidation.declaredConstructor(Table.class, String.class, BigDecimal.class, String.class);

	private final Locale before = Locale.getDefault();

	@BeforeEach
	void germanJvm() throws Exception {
		Locale.setDefault(Locale.GERMANY);
		forgetValidator();
	}

	@AfterEach
	void restore() throws Exception {
		Locale.setDefault(before);
		forgetValidator();
	}

	/** The record's validator is shared by all tests of this class, and may have been built with another default locale. */
	private static void forgetValidator() throws Exception {
		Field validators = ConstructorValidation.class.getDeclaredField("VALIDATORS");
		validators.setAccessible(true);
		((ClassValue<?>) validators.get(null)).remove(Table.class);
		ResourceBundle.clearCache();
	}

	@Test
	void fieldViolationsAreEnglish() {
		assertThat(FieldViolation.of(ConstructorValidation.validateParameters(CANONICAL, "", BigDecimal.TEN, "3")))
			.extracting(FieldViolation::message)
			.containsExactlyInAnyOrder("must not be blank", "must be less than or equal to 9.50",
				"must be an even number of seats");
	}

	@Test
	void theExceptionOfRequireValidIsEnglish() {
		assertThatThrownBy(() -> ConstructorValidation.requireValid(CANONICAL, " ", BigDecimal.ONE, "3"))
			.hasMessage("name: must not be blank; seats: must be an even number of seats");
	}
}
