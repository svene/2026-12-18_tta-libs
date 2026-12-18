package io.github.svene.tta.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks the constructor of a {@link DomainValue} record that carries the constraints for text input, e.g. a form
 * field or a JSON string. It takes one {@code String} per component, in component order and with the components'
 * names; {@code tta-validation-processor} checks that at compile time and then generates
 * {@code XxxConstraints.parse(String...)}. The constructor is never invoked by the generated code: it only carries the
 * constraints, and records require it to delegate to the canonical one.
 *
 * <p>The generated {@code parse(String...)} first checks these constraints, then converts each text to its component's
 * type and checks the components' constraints. The constraints here must make the conversion succeed, e.g. a
 * {@code @Pattern} for a number; otherwise the conversion's exception escapes {@code parse}. Built-in conversions:
 * {@code String}, {@code int}, {@code long}, {@code Integer}, {@code Long}, {@code boolean}, {@code Boolean},
 * {@code BigDecimal}, {@code LocalDate}, {@code LocalDateTime} and enums; any other type converts through its static
 * {@code parse(String)} or {@code valueOf(String)}. Text is trimmed before it is converted, except for a
 * {@code String}; for a component of a reference type other than {@code String}, null or blank text becomes null.
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.CONSTRUCTOR)
public @interface TextForm {
}
