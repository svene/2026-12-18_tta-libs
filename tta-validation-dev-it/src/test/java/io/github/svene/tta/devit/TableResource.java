package io.github.svene.tta.devit;

import io.github.svene.tta.validation.ConstructorValidation;
import io.github.svene.tta.validation.FieldViolation;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import java.util.stream.Collectors;

/** What {@link ConstructorValidation} makes of an invalid {@link Table}. The test edits {@link #VERSION}. */
@Path("/")
public class TableResource {

	private static final String VERSION = "version 1";

	@GET
	@Path("version")
	public String version() {
		return VERSION;
	}

	@GET
	@Path("violations")
	public String violations() {
		var constructor = ConstructorValidation.declaredConstructor(Table.class, String.class, int.class);
		return FieldViolation.of(ConstructorValidation.validateParameters(constructor, " ", 3)).stream()
			.map(violation -> violation.path() + ": " + violation.message())
			.collect(Collectors.joining("; "));
	}

	@GET
	@Path("constrained")
	public String constrained() {
		var constructor = ConstructorValidation.declaredConstructor(Table.class, String.class, int.class);
		var descriptor = ConstructorValidation.describe(constructor);
		return descriptor == null ? "none" : descriptor.getParameterDescriptors().stream()
			.filter(parameter -> parameter.hasConstraints())
			.map(parameter -> parameter.getName())
			.collect(Collectors.joining(", "));
	}
}
