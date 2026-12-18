package io.github.svene.tta.validation.processor;

import javax.lang.model.element.TypeElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.type.WildcardType;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Type names for generated source, without type-use annotations: {@code TypeMirror.toString()} gives
 * {@code @jakarta.validation.constraints.NotBlank java.lang.String} for a constrained record component.
 */
final class TypeNames {

	private TypeNames() {}

	/** The fully qualified name, with type arguments, e.g. {@code java.util.List<java.lang.String>}. */
	static String of(TypeMirror type) {
		if (type.getKind().isPrimitive()) {
			return type.getKind().name().toLowerCase(Locale.ROOT);
		}
		return switch (type) {
			case DeclaredType declared -> {
				String raw = ((TypeElement) declared.asElement()).getQualifiedName().toString();
				yield declared.getTypeArguments().isEmpty()
					? raw
					: raw + declared.getTypeArguments().stream().map(TypeNames::of).collect(Collectors.joining(", ", "<", ">"));
			}
			case ArrayType array -> of(array.getComponentType()) + "[]";
			case WildcardType wildcard when wildcard.getExtendsBound() != null -> "? extends " + of(wildcard.getExtendsBound());
			case WildcardType wildcard when wildcard.getSuperBound() != null -> "? super " + of(wildcard.getSuperBound());
			case WildcardType ignored -> "?";
			case TypeVariable variable -> variable.asElement().getSimpleName().toString();
			default -> type.toString();
		};
	}
}
