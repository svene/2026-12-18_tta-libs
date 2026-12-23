package io.github.svene.tta.validation;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.MessageInterpolator;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.metadata.ConstructorDescriptor;
import org.hibernate.validator.messageinterpolation.ResourceBundleMessageInterpolator;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Shared plumbing for Domain values: each record validates candidate arguments against the parameter constraints of
 * one of its own constructors, without invoking it. The code that {@code tta-validation-processor} generates calls it;
 * so may hand-written code.
 */
public final class ConstructorValidation {

	/**
	 * Created in a static initializer, unlike the {@link #VALIDATORS}: Quarkus runs those while it builds a native image,
	 * where Expression Language's implementation can still be looked up. At run time it can't (HV000183).
	 */
	private static final MessageInterpolator ENGLISH_MESSAGES = new EnglishMessages(new ResourceBundleMessageInterpolator());

	/**
	 * A validator per record, kept with the record's class. In dev mode Quarkus loads the application's records anew at
	 * each live reload, but not this class. A validator kept in a plain static field would then be the one of the
	 * application before, which reports no violations for records it does not know, and would keep that application's
	 * classes in memory.
	 *
	 * <p>Created on first use, never in a static initializer: a native image runs static initializers while it is built,
	 * before Quarkus starts, and would keep Hibernate Validator's plain factory, which cannot create constraint
	 * validators in a native image (HV000064).
	 */
	private static final ClassValue<Validator> VALIDATORS = new ClassValue<>() {
		@Override
		protected Validator computeValue(Class<?> record) {
			// Within Quarkus, this is the running application's factory, not a new one
			return Validation.buildDefaultValidatorFactory().usingContext()
				.messageInterpolator(ENGLISH_MESSAGES)
				.getValidator();
		}
	};

	private ConstructorValidation() {}

	/**
	 * Messages go into logs and a problem's {@code detail}, so they stay English whatever the JVM's locale or a
	 * request's {@code Accept-Language}.
	 *
	 * <p>It asks for {@link Locale#ROOT}, the bundles without a language suffix, which are the English ones. For
	 * {@link Locale#ENGLISH}, a project without a {@code ValidationMessages_en.properties} would get its bundle for the
	 * JVM's default locale.
	 *
	 * <p>This interpolator reads the bundles as plain {@code .properties} resources, which a native image leaves out by
	 * default: {@code META-INF/native-image/.../reachability-metadata.json} includes them. Without it the message is the bare
	 * key, e.g. {@code {jakarta.validation.constraints.NotBlank.message}}.
	 *
	 * @param messages Hibernate Validator's default interpolator, not the factory's: within Quarkus that one has only the
	 *                 application's locales loaded, and throws for any other. Created directly, because
	 *                 {@code Validation.byDefaultProvider()} finds no provider in a native image
	 */
	private record EnglishMessages(MessageInterpolator messages) implements MessageInterpolator {

		@Override
		public String interpolate(String template, Context context) {
			return messages.interpolate(template, context, Locale.ROOT);
		}

		@Override
		public String interpolate(String template, Context context, Locale locale) {
			return interpolate(template, context);
		}
	}

	/**
	 * Looks up a declared constructor by its parameter types; a missing one is a programming error.
	 *
	 * @param type           the record
	 * @param parameterTypes the constructor's parameter types
	 * @param <T>            the record's type
	 * @return the constructor, private or not
	 * @throws IllegalStateException if {@code type} declares no such constructor
	 */
	public static <T> Constructor<T> declaredConstructor(Class<T> type, Class<?>... parameterTypes) {
		try {
			return type.getDeclaredConstructor(parameterTypes);
		} catch (NoSuchMethodException e) {
			throw new IllegalStateException(e);
		}
	}

	/**
	 * Validates {@code args} against {@code constructor}'s parameter constraints, without invoking it.
	 *
	 * @param constructor the constructor whose parameter constraints apply
	 * @param args        the candidate arguments, one per parameter
	 * @param <T>         the record's type
	 * @return every violation; empty if the arguments are valid
	 */
	public static <T> Set<ConstraintViolation<T>> validateParameters(Constructor<T> constructor, Object... args) {
		return VALIDATORS.get(constructor.getDeclaringClass()).forExecutables().validateConstructorParameters(constructor, args);
	}

	/**
	 * For trusted data, e.g. in a record's compact constructor: validates {@code args} against {@code constructor}'s
	 * parameter constraints and throws if one is violated.
	 *
	 * @param constructor the constructor whose parameter constraints apply
	 * @param args        the arguments, one per parameter
	 * @param <T>         the record's type
	 * @throws IllegalArgumentException on a violation, with every violation as {@code parameter: message}, sorted
	 */
	public static <T> void requireValid(Constructor<T> constructor, Object... args) {
		Set<ConstraintViolation<T>> violations = validateParameters(constructor, args);
		if (!violations.isEmpty()) {
			throw new IllegalArgumentException(violations.stream()
				.map(v -> parameter(v) + ": " + v.getMessage())
				.sorted()
				.collect(Collectors.joining("; ")));
		}
	}

	/** The name of the parameter a violation is about: the last node of its path. */
	private static String parameter(ConstraintViolation<?> violation) {
		String name = "";
		for (var node : violation.getPropertyPath()) {
			name = node.getName();
		}
		return name;
	}

	/**
	 * The parameter constraints of {@code constructor}, e.g. for a form's view model.
	 *
	 * @param constructor the constructor
	 * @return its constraints; null if it has none
	 */
	public static ConstructorDescriptor describe(Constructor<?> constructor) {
		return VALIDATORS.get(constructor.getDeclaringClass()).getConstraintsForClass(constructor.getDeclaringClass())
			.getConstraintsForConstructor(constructor.getParameterTypes());
	}

	/**
	 * Fails loud if code generated from {@code record} is stale: called first in the generated code's static
	 * initializer, it compares the components the code was generated for with the record's components now. They differ
	 * when the record was compiled without the processor, e.g. by a tool that compiles only changed files.
	 *
	 * @param record    the {@link DomainValue} record
	 * @param generated the simple name of the generated class, for the message
	 * @param names     the names of the components the code was generated for, in order
	 * @param types     their erased types, in the same order
	 * @throws StaleGeneratedCodeError if the components differ, with a message that names the fix
	 */
	public static void checkComponents(Class<? extends Record> record, String generated, List<String> names,
	                                   List<Class<?>> types) {
		RecordComponent[] components = record.getRecordComponents();
		List<String> actualNames = Arrays.stream(components).map(RecordComponent::getName).toList();
		List<Class<?>> actualTypes = Arrays.stream(components).<Class<?>>map(RecordComponent::getType).toList();
		if (actualNames.equals(names) && actualTypes.equals(types)) {
			return;
		}
		throw new StaleGeneratedCodeError(generated + " was generated for "
			+ signature(record, names, types) + ", but the record is now "
			+ signature(record, actualNames, actualTypes)
			+ ". The generated code is stale: rebuild with Maven (e.g. mvn compile), restart Quarkus dev mode, "
			+ "or rebuild the project in the IDE, so that tta-validation-processor runs again.");
	}

	private static String signature(Class<?> record, List<String> names, List<Class<?>> types) {
		return IntStream.range(0, Math.min(names.size(), types.size()))
			.mapToObj(i -> types.get(i).getSimpleName() + " " + names.get(i))
			.collect(Collectors.joining(", ", record.getSimpleName() + "(", ")"));
	}
}
