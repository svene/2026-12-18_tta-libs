package io.github.svene.tta.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a top-level record as a Domain value. For a record {@code Xxx}, {@code tta-validation-processor} generates,
 * in the record's package:
 * <ul>
 *   <li>{@code ParsedXxx}: the sealed result of a parse, either the {@code Xxx} itself or {@code ParsedXxx.Invalid}
 *       with every violation;</li>
 *   <li>{@code XxxConstraints}: package-private, the {@code parse(...)}, {@code validate(...)} and
 *       {@code requireValid(...)} logic, typed, through {@link ConstructorValidation}.</li>
 * </ul>
 * The record implements {@code ParsedXxx}, calls {@code XxxConstraints.requireValid(...)} from its compact constructor
 * and keeps one-line {@code static ParsedXxx parse(...)} delegates, so callers write {@code Xxx.parse(...)}:
 * <pre>{@code
 * @DomainValue
 * public record Reservation(@NotBlank String name, @Positive int persons) implements ParsedReservation {
 *
 *     public Reservation {
 *         ReservationConstraints.requireValid(name, persons);
 *     }
 *
 *     @TextForm
 *     private Reservation(@NotBlank String name,
 *                         @NotBlank @Pattern(regexp = "\\s*([+-]?\\d{1,9}\\s*)?", message = "must be a number") String persons) {
 *         this(name, Integer.parseInt(persons.trim()));
 *     }
 *
 *     public static ParsedReservation parse(String name, int persons) {
 *         return ReservationConstraints.parse(name, persons);
 *     }
 *
 *     public static ParsedReservation parse(String name, String persons) {
 *         return ReservationConstraints.parse(name, persons);
 *     }
 * }
 * }</pre>
 *
 * @see TextForm
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface DomainValue {
}
