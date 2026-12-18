package io.github.svene.tta.validation.processor;

import io.github.svene.tta.validation.StaleGeneratedCodeError;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

class DomainValueProcessorTest {

	@TempDir
	Path dir;

	private static final String IMPORTS = """
		package p;

		import io.github.svene.tta.validation.DomainValue;
		import io.github.svene.tta.validation.TextForm;
		import jakarta.validation.constraints.*;
		""";

	/** A record as a project writes it, with {@code body} after the compact constructor; line 8 is the record line. */
	private static String reservation(String components, String args, String body) {
		return IMPORTS + """

			@DomainValue
			public record Reservation(%s) implements ParsedReservation {
				public Reservation {
					ReservationConstraints.requireValid(%s);
				}
			%s
			}
			""".formatted(components, args, body);
	}

	private Compiler.Result compile(String source) {
		return Compiler.compile(dir, Map.of("p.Reservation", source));
	}

	@Test
	void aCorrectRecordCompilesWithoutDiagnostics() {
		Compiler.Result result = compile(reservation("@NotBlank String name, @Positive int persons", "name, persons", """
				@TextForm
				private Reservation(@NotBlank String name, @NotBlank String persons) {
					this(name, Integer.parseInt(persons));
				}

				public static ParsedReservation parse(String name, int persons) {
					return ReservationConstraints.parse(name, persons);
				}

				public static ParsedReservation parse(String name, String persons) {
					return ReservationConstraints.parse(name, persons);
				}
			"""));

		assertThat(result.diagnostics()).isEmpty();
		assertThat(result.success()).isTrue();
		assertThat(result.generatedSource("p/ParsedReservation.java"))
			.contains("public sealed interface ParsedReservation permits p.Reservation, ParsedReservation.Invalid");
	}

	@Test
	void typeUseAnnotationsDoNotLeakIntoGeneratedSignatures() {
		Compiler.Result result = compile(reservation(
			"@NotEmpty java.util.List<@NotBlank String> names, java.util.Map<String, @NotNull Integer> counts",
			"names, counts", ""));

		assertThat(result.errors()).isEmpty();
		assertThat(result.generatedSource("p/ReservationConstraints.java"))
			.contains("static void requireValid(java.util.List<java.lang.String> names, "
				+ "java.util.Map<java.lang.String, java.lang.Integer> counts)")
			.doesNotContain("@jakarta", "@NotBlank", "@NotNull", "@NotEmpty");
	}

	@Test
	void aTextFormParameterThatIsNotAString() {
		assertThat(compile(reservation("String name, int persons", "name, persons", """
				@TextForm
				private Reservation(String name, Integer persons) {
					this(name, persons.intValue());
				}

				static ParsedReservation parse(String name, Integer persons) {
					return ReservationConstraints.parse(name, persons);
				}
			""")).errors())
			.containsExactly("13: @TextForm parameter 'persons' must be a String, not java.lang.Integer");
	}

	@Test
	void aTextFormParameterNamedOtherwiseThanItsComponent() {
		assertThat(compile(reservation("String name, int persons", "name, persons", """
				@TextForm
				private Reservation(String name, String guests) {
					this(name, Integer.parseInt(guests));
				}

				static ParsedReservation parse(String name, String guests) {
					return ReservationConstraints.parse(name, guests);
				}
			""")).errors())
			.containsExactly("13: @TextForm parameter 2 is 'guests', the component is 'persons'");
	}

	@Test
	void aTextFormWithTheWrongNumberOfParameters() {
		assertThat(compile(reservation("String name, int persons", "name, persons", """
				@TextForm
				private Reservation(String name) {
					this(name, 1);
				}

				static ParsedReservation parse(String name) {
					return ReservationConstraints.parse(name);
				}
			""")).errors())
			.containsExactly("13: @TextForm needs one String per component (2), found 1");
	}

	@Test
	void aComponentWithoutTextConversion() {
		assertThat(compile(reservation("String name, Object persons", "name, persons", """
				@TextForm
				private Reservation(String name, String persons, int unused) {
					this(name, persons);
				}
			""")).errors())
			.containsExactly("13: @TextForm needs one String per component (2), found 3");

		assertThat(compile(reservation("String name, java.util.List<String> tags", "name, tags", """
				@TextForm
				private Reservation(String name, String tags) {
					this(name, java.util.List.of(tags));
				}
			""")).errors())
			.containsExactly("8: no text conversion for java.util.List<java.lang.String> of 'tags' (@TextForm); supported: "
				+ TextConversions.SUPPORTED);
	}

	@Test
	void aPrivateFactoryIsNoConversion() {
		Compiler.Result result = Compiler.compile(dir, Map.of(
			"p.Reservation", reservation("String name, Slug slug", "name, slug", """
					@TextForm
					private Reservation(String name, String slug) {
						this(name, new Slug(slug));
					}
				"""),
			"p.Slug", """
				package p;
				record Slug(String value) {
					private static Slug parse(String text) { return new Slug(text); }
				}
				"""));

		assertThat(result.errors()).singleElement().asString().startsWith("8: no text conversion for p.Slug of 'slug'");
	}

	@Test
	void aPackagePrivateFactoryInTheSamePackageIsAConversion() {
		Compiler.Result result = Compiler.compile(dir, Map.of(
			"p.Reservation", reservation("String name, Slug slug", "name, slug", """
					@TextForm
					private Reservation(String name, String slug) {
						this(name, new Slug(slug));
					}
				"""),
			"p.Slug", """
				package p;
				record Slug(String value) {
					static Slug valueOf(CharSequence text) { return new Slug(text.toString()); }
				}
				"""));

		assertThat(result.errors()).isEmpty();
		assertThat(result.generatedSource("p/ReservationConstraints.java")).contains("p.Slug.valueOf(slug.trim())");
	}

	@Test
	void twoTextForms() {
		assertThat(compile(reservation("String name, int persons", "name, persons", """
				@TextForm
				private Reservation(String name, String persons) {
					this(name, Integer.parseInt(persons));
				}

				@TextForm
				private Reservation(String name, String persons, String extra) {
					this(name, persons);
				}
			""")).errors())
			.containsExactly("18: only one @TextForm constructor per record");
	}

	@Test
	void aRecordThatDoesNotImplementItsParsedInterface() {
		String source = reservation("String name", "name", "").replace(" implements ParsedReservation", "");

		assertThat(compile(source).errors())
			.containsExactly("8: a @DomainValue record implements its generated sealed interface: "
				+ "add 'implements ParsedReservation'");
	}

	@Test
	void domainValueOnAClass() {
		assertThat(Compiler.compile(dir, Map.of("p.Table", IMPORTS + """

			@DomainValue
			public class Table {
			}
			""")).errors())
			.containsExactly("8: @DomainValue goes on a record, not on a class");
	}

	@Test
	void domainValueOnANestedOrGenericRecord() {
		assertThat(Compiler.compile(dir, Map.of("p.Outer", IMPORTS + """

			public class Outer {
				@DomainValue
				record Inner(String name) {
				}
			}
			""")).errors())
			.containsExactly("9: @DomainValue goes on a top-level record: ParsedXxx and XxxConstraints are generated next to it");

		assertThat(Compiler.compile(dir.resolve("generic"), Map.of("p.Box", IMPORTS + """

			@DomainValue
			public record Box<T>(T value) {
			}
			""")).errors())
			.containsExactly("8: a @DomainValue record cannot be generic");
	}

	@Test
	void textFormOutsideADomainValue() {
		assertThat(Compiler.compile(dir, Map.of("p.Table", IMPORTS + """

			public record Table(int seats) {
				@TextForm
				private Table(String seats) {
					this(Integer.parseInt(seats));
				}
			}
			""")).errors())
			.containsExactly("9: @TextForm goes on a constructor of a @DomainValue record");
	}

	@Test
	void staleGeneratedCodeFailsLoudAndNamesTheFix() throws Exception {
		Compiler.Result v1 = compile(reservation("String name, String note", "name, note", """
				public static ParsedReservation parse(String name, String note) {
					return ReservationConstraints.parse(name, note);
				}
			"""));
		assertThat(v1.errors()).isEmpty();
		// The components are renamed, and only the record is compiled again, without the processor.
		Compiler.Result v2 = Compiler.compile(dir.resolve("v2"), Map.of("p.Reservation",
				reservation("String title, String note", "title, note", """
					public static ParsedReservation parse(String title, String note) {
						return ReservationConstraints.parse(title, note);
					}
				""")),
			false, List.of(v1.classes()));
		assertThat(v2.errors()).isEmpty();

		try (URLClassLoader loader = new URLClassLoader(new URL[]{
			v2.classes().toUri().toURL(), v1.classes().toUri().toURL()}, getClass().getClassLoader())) {
			Class<?> reservation = loader.loadClass("p.Reservation");
			Throwable thrown = catchThrowable(() -> reservation.getMethod("parse", String.class, String.class)
				.invoke(null, "Ada", "window"));

			assertThat(thrown).isInstanceOf(InvocationTargetException.class);
			assertThat(thrown.getCause())
				.isInstanceOf(StaleGeneratedCodeError.class)
				.hasMessage("ReservationConstraints was generated for Reservation(String name, String note), but the "
					+ "record is now Reservation(String title, String note). The generated code is stale: rebuild with "
					+ "Maven (e.g. mvn compile), restart Quarkus dev mode, or rebuild the project in the IDE, so that "
					+ "tta-validation-processor runs again.");
		}
	}
}
