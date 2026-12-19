package io.github.svene.tta.validation;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.LuhnCheck;
import org.hibernate.validator.constraints.Mod10Check;
import org.hibernate.validator.constraints.Mod11Check;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.junit.jupiter.api.Test;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Constructor;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class MessageCodeTest {

	private static final String JAKARTA = "jakarta.validation.constraints.";
	private static final String HIBERNATE = "org.hibernate.validator.constraints.";

	record Limit(@Max(2000) int value) {
	}

	record Price(@DecimalMax(value = "9.50", inclusive = false) java.math.BigDecimal value) {
	}

	record Literal(@Pattern(regexp = "\\d+", message = "must be a number") String value) {
	}

	record TwoKeys(@Max(value = 1, message = "{first} {second}") int value) {
	}

	record OwnKey(@Pattern(regexp = "\\d+", flags = {Pattern.Flag.DOTALL, Pattern.Flag.COMMENTS},
		message = "{shop.Number.message}") String value) {
	}

	record Luhn(@LuhnCheck String value) {
	}

	record Mod10(@Mod10Check String value) {
	}

	record Mod11(@Mod11Check String value) {
	}

	record Longest(@DurationMax(days = 2, minutes = 90, seconds = 1, millis = 50) Duration value) {
	}

	record Shortest(@DurationMin(nanos = 20) Duration value) {
	}

	record NotNegative(@DurationMin Duration value) {
	}

	record Custom(@Everything(type = String.class, numbers = {1, 2}) String value) {
	}

	@Constraint(validatedBy = Never.class)
	@Retention(RetentionPolicy.RUNTIME)
	@interface Everything {
		String message() default "{shop.Everything.message}";

		Class<?>[] groups() default {};

		Class<? extends Payload>[] payload() default {};

		Class<?> type();

		int[] numbers();

		char letter() default 'x';

		boolean flag() default true;
	}

	/** Reports a message of its own instead of the annotation's. */
	public static class Never implements ConstraintValidator<Everything, String> {
		@Override
		public boolean isValid(String value, ConstraintValidatorContext context) {
			context.disableDefaultConstraintViolation();
			context.buildConstraintViolationWithTemplate("{shop.Other.message}").addConstraintViolation();
			return false;
		}
	}

	@Test
	void theCodeIsTheMessageKeyAndTheParametersAreTheAttributes() {
		FieldViolation violation = violation(Limit.class, 2001);

		assertThat(violation.message()).isEqualTo("must be less than or equal to 2000");
		assertThat(violation.code()).isEqualTo(JAKARTA + "Max.message");
		assertThat(violation.params()).isEqualTo(Map.of("value", 2000L));
	}

	@Test
	void textStaysText() {
		assertThat(violation(Price.class, new java.math.BigDecimal("9.50")).params())
			.isEqualTo(Map.of("value", "9.50", "inclusive", false));
	}

	@Test
	void aMessageThatIsNotOneKeyHasNoCode() {
		assertThat(violation(Literal.class, "x")).isEqualTo(new FieldViolation(List.of("value"), "must be a number"));
		assertThat(constraint(Literal.class)).isEmpty();
		assertThat(violation(TwoKeys.class, 2).code()).isNull();
	}

	@Test
	void aProjectsOwnKeyIsACode() {
		FieldViolation violation = violation(OwnKey.class, "x");

		assertThat(violation.code()).isEqualTo("shop.Number.message");
		assertThat(violation.params()).isEqualTo(Map.of("regexp", "\\d+", "flags", List.of("DOTALL", "COMMENTS")));
	}

	@Test
	void checkDigitsHaveTheRejectedValue() {
		assertThat(violation(Luhn.class, "126").code()).isEqualTo(HIBERNATE + "LuhnCheck.message");
		assertThat(violation(Luhn.class, "126").params()).containsEntry("validatedValue", "126");
		assertThat(violation(Mod10.class, "126").params()).containsEntry("validatedValue", "126");
		assertThat(violation(Mod11.class, "126").params()).containsEntry("validatedValue", "126");
		assertThat(violation(Limit.class, 2001).params()).doesNotContainKey("validatedValue");
		assertThat(constraint(Luhn.class).orElseThrow().params()).doesNotContainKey("validatedValue");
	}

	@Test
	void durationsHaveTheirUnitsAsIso8601() {
		FieldViolation violation = violation(Longest.class, Duration.ofDays(9));

		assertThat(violation.code()).isEqualTo(HIBERNATE + "time.DurationMax.message");
		assertThat(violation.params()).containsEntry("duration", "P2DT90M1.05S").containsEntry("days", 2L)
			.containsEntry("inclusive", true);
		assertThat(Duration.parse("P2DT90M1.05S"))
			.isEqualTo(Duration.ofDays(2).plusMinutes(90).plusSeconds(1).plusMillis(50));
		assertThat(constraint(Shortest.class).orElseThrow().params()).containsEntry("duration", "PT0.00000002S");
		assertThat(constraint(NotNegative.class).orElseThrow().params()).containsEntry("duration", "PT0S");
	}

	@Test
	void aConstraintHasTheSameCodeAndParametersAsItsViolation() {
		FieldViolation violation = violation(Limit.class, 2001);

		assertThat(constraint(Limit.class)).contains(new MessageCode(violation.code(), violation.params()));
	}

	@Test
	void parametersArePlainDataAndTheViolationsOwnMessageWins() {
		Map<String, Object> params = Map.of("type", "java.lang.String", "numbers", List.of(1, 2), "letter", "x",
			"flag", true);

		assertThat(constraint(Custom.class)).contains(new MessageCode("shop.Everything.message", params));
		assertThat(violation(Custom.class, "x").code()).isEqualTo("shop.Other.message");
		assertThat(violation(Custom.class, "x").params()).isEqualTo(params);
	}

	private static Constructor<?> constructor(Class<? extends Record> type) {
		return type.getDeclaredConstructors()[0];
	}

	private static FieldViolation violation(Class<? extends Record> type, Object value) {
		List<FieldViolation> violations =
			FieldViolation.of(ConstructorValidation.validateParameters(constructor(type), value));
		assertThat(violations).hasSize(1);
		return violations.getFirst();
	}

	private static Optional<MessageCode> constraint(Class<? extends Record> type) {
		return MessageCode.of(ConstructorValidation.describe(constructor(type)).getParameterDescriptors().getFirst()
			.getConstraintDescriptors().iterator().next());
	}
}
