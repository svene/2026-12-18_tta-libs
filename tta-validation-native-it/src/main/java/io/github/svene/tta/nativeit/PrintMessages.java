package io.github.svene.tta.nativeit;

import io.github.svene.tta.validation.ConstructorValidation;
import io.github.svene.tta.validation.FieldViolation;
import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.annotations.QuarkusMain;

import java.math.BigDecimal;
import java.util.Locale;

/** Prints the default locale, then the messages of an invalid {@link Table}. */
@QuarkusMain
public class PrintMessages implements QuarkusApplication {

	@Override
	public int run(String... args) {
		System.out.println("locale: " + Locale.getDefault().getLanguage());
		var constructor = ConstructorValidation.declaredConstructor(Table.class, String.class, BigDecimal.class, int.class);
		FieldViolation.of(ConstructorValidation.validateParameters(constructor, " ", BigDecimal.TEN, 3))
			.forEach(violation -> System.out.println(violation.path() + ": " + violation.message()));
		return 0;
	}
}
