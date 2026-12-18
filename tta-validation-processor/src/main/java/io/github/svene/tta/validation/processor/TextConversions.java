package io.github.svene.tta.validation.processor;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * How a text argument of {@code parse(String...)} becomes its component's type. Built in: {@code String},
 * {@code int}, {@code long}, {@code Integer}, {@code Long}, {@code boolean}, {@code Boolean}, {@code BigDecimal},
 * {@code LocalDate}, {@code LocalDateTime} and enums; any other type through its static {@code parse(String)}, else
 * its static {@code valueOf(String)}. Text is trimmed, except for a {@code String}; for a reference type other than
 * {@code String}, null or blank text becomes null.
 */
final class TextConversions {

	/** Supported types, for the error message. */
	static final String SUPPORTED = "String, int, long, Integer, Long, boolean, Boolean, BigDecimal, LocalDate, "
		+ "LocalDateTime, enums, and any type with a static parse(String) or valueOf(String)";

	/** {@code %s} is the (trimmed) text expression. */
	private static final Map<String, String> BUILT_IN = Map.of(
		"int", "java.lang.Integer.parseInt(%s)",
		"long", "java.lang.Long.parseLong(%s)",
		"boolean", "java.lang.Boolean.parseBoolean(%s)",
		"java.lang.Integer", "java.lang.Integer.valueOf(%s)",
		"java.lang.Long", "java.lang.Long.valueOf(%s)",
		"java.lang.Boolean", "java.lang.Boolean.valueOf(%s)",
		"java.math.BigDecimal", "new java.math.BigDecimal(%s)",
		"java.time.LocalDate", "java.time.LocalDate.parse(%s)",
		"java.time.LocalDateTime", "java.time.LocalDateTime.parse(%s)"
	);

	private final Elements elements;
	private final Types types;

	TextConversions(Elements elements, Types types) {
		this.elements = elements;
		this.types = types;
	}

	/**
	 * The expression that converts the {@code String} variable {@code text} to {@code type}, or empty if there is none.
	 *
	 * @param from the class the expression is written into, for access checks
	 */
	Optional<String> expression(TypeMirror type, String text, TypeElement from) {
		String name = TypeNames.of(type);
		if (name.equals("java.lang.String")) {
			return Optional.of(text);
		}
		String trimmed = text + ".trim()";
		String builtIn = BUILT_IN.get(name);
		if (builtIn != null) {
			return Optional.of(type.getKind().isPrimitive() ? builtIn.formatted(trimmed) : nullIfBlank(text, builtIn.formatted(trimmed)));
		}
		if (type.getKind() != TypeKind.DECLARED || !((DeclaredType) type).getTypeArguments().isEmpty()) {
			return Optional.empty();
		}
		TypeElement element = (TypeElement) ((DeclaredType) type).asElement();
		String raw = TypeNames.of(types.erasure(type));
		if (element.getKind() == ElementKind.ENUM) {
			return Optional.of(nullIfBlank(text, raw + ".valueOf(" + trimmed + ")"));
		}
		return factory(element, type, "parse", from)
			.or(() -> factory(element, type, "valueOf", from))
			.map(method -> nullIfBlank(text, raw + "." + method + "(" + trimmed + ")"));
	}

	private static String nullIfBlank(String text, String conversion) {
		return "(" + text + " == null || " + text + ".isBlank() ? null : " + conversion + ")";
	}

	/** A static {@code name(String)} or {@code name(CharSequence)} of {@code element} that returns {@code type}. */
	private Optional<String> factory(TypeElement element, TypeMirror type, String name, TypeElement from) {
		TypeMirror string = elements.getTypeElement("java.lang.String").asType();
		List<ExecutableElement> methods = ElementFilter.methodsIn(elements.getAllMembers(element));
		return methods.stream()
			.filter(m -> m.getSimpleName().contentEquals(name))
			.filter(m -> m.getModifiers().contains(Modifier.STATIC))
			.filter(m -> m.getParameters().size() == 1)
			.filter(m -> types.isAssignable(string, m.getParameters().getFirst().asType()))
			.filter(m -> types.isAssignable(m.getReturnType(), type))
			.filter(m -> accessible(m, from))
			.findFirst()
			.map(m -> name);
	}

	private boolean accessible(Element member, TypeElement from) {
		if (member.getModifiers().contains(Modifier.PUBLIC)) {
			return true;
		}
		if (member.getModifiers().contains(Modifier.PRIVATE)) {
			return false;
		}
		return elements.getPackageOf(member).equals(elements.getPackageOf(from));
	}
}
