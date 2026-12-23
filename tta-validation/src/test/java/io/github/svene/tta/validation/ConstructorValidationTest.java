package io.github.svene.tta.validation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.Constructor;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConstructorValidationTest {

	record Table(@NotBlank String name, @Positive int seats) {
	}

	private static final Constructor<Table> CANONICAL =
		ConstructorValidation.declaredConstructor(Table.class, String.class, int.class);

	@Test
	void theValidatorIsNotBuiltWhenTheClassIsInitialized() throws Exception {
		// A fresh class loader, so that this test initializes the class itself: a Validator built in a static
		// initializer breaks native images (HV000064).
		String factory = "org.hibernate.validator.internal.engine.ValidatorFactoryImpl";
		var loaded = ConcurrentHashMap.<String>newKeySet();
		try (var loader = new URLClassLoader(classPath(), ClassLoader.getPlatformClassLoader()) {
			@Override
			protected Class<?> findClass(String name) throws ClassNotFoundException {
				loaded.add(name);
				return super.findClass(name);
			}
		}) {
			Class<?> fresh = Class.forName(ConstructorValidation.class.getName(), true, loader);
			assertThat(loaded).contains(fresh.getName()).doesNotContain(factory);

			Constructor<?> constructor = loader.loadClass(Table.class.getName()).getDeclaredConstructors()[0];
			fresh.getMethod("describe", Constructor.class).invoke(null, constructor);
			assertThat(loaded).contains(factory);
		}
	}

	private static URL[] classPath() throws MalformedURLException {
		var urls = new ArrayList<URL>();
		for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
			urls.add(Path.of(entry).toUri().toURL());
		}
		return urls.toArray(URL[]::new);
	}

	@Test
	void validatesParametersWithoutInvokingTheConstructor() {
		assertThat(FieldViolation.of(ConstructorValidation.validateParameters(CANONICAL, "", 0))).containsExactly(
			new FieldViolation(List.of("name"), "must not be blank",
				"jakarta.validation.constraints.NotBlank.message", Map.of()),
			new FieldViolation(List.of("seats"), "must be greater than 0",
				"jakarta.validation.constraints.Positive.message", Map.of()));
		assertThat(ConstructorValidation.validateParameters(CANONICAL, "window", 2)).isEmpty();
	}

	@Test
	void requireValidNamesEveryViolationInOrder() {
		assertThatThrownBy(() -> ConstructorValidation.requireValid(CANONICAL, " ", -1))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("name: must not be blank; seats: must be greater than 0");
		ConstructorValidation.requireValid(CANONICAL, "window", 2);
	}

	@Test
	void describesTheConstraints() {
		assertThat(ConstructorValidation.describe(CANONICAL).getParameterDescriptors())
			.extracting(p -> p.getName()).containsExactly("name", "seats");
	}

	@Test
	void aMissingConstructorIsAProgrammingError() {
		assertThatThrownBy(() -> ConstructorValidation.declaredConstructor(Table.class, String.class))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void checkComponentsAcceptsTheRecordAsItIs() {
		ConstructorValidation.checkComponents(Table.class, "TableConstraints", List.of("name", "seats"),
			List.of(String.class, int.class));
	}

	@Test
	void checkComponentsFailsLoudOnStaleCode() {
		assertThatThrownBy(() -> ConstructorValidation.checkComponents(Table.class, "TableConstraints",
			List.of("seats", "name"), List.of(int.class, String.class)))
			.isInstanceOf(StaleGeneratedCodeError.class)
			.isInstanceOf(IncompatibleClassChangeError.class)
			.hasMessageStartingWith("TableConstraints was generated for Table(int seats, String name), but the record "
				+ "is now Table(String name, int seats). The generated code is stale: rebuild");
	}
}
