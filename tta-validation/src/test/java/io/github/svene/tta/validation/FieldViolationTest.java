package io.github.svene.tta.validation;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FieldViolationTest {

	@Test
	void ofItemPrefixesThePathAndSorts() {
		List<FieldViolation> item = List.of(
			new FieldViolation(List.of("quantity"), "must be greater than 0"),
			new FieldViolation(List.of("dish"), "must not be blank"));

		assertThat(FieldViolation.ofItem("items", 1, item)).containsExactly(
			new FieldViolation(List.of("items", "1", "dish"), "must not be blank"),
			new FieldViolation(List.of("items", "1", "quantity"), "must be greater than 0"));
	}

	@Test
	void ofItemKeepsTheCodeAndItsParameters() {
		List<FieldViolation> item = List.of(
			new FieldViolation(List.of("quantity"), "must be at most 9", "Max.message", Map.of("value", 9)));

		assertThat(FieldViolation.ofItem("items", 0, item)).containsExactly(
			new FieldViolation(List.of("items", "0", "quantity"), "must be at most 9", "Max.message", Map.of("value", 9)));
	}

	@Test
	void theTextForLogsHasNoCode() {
		assertThat(new FieldViolation(List.of("persons"), "must be at most 9", "Max.message", Map.of("value", 9)))
			.hasToString("FieldViolation[path=[persons], message=must be at most 9]");
	}

	@Test
	void thePathIsACopy() {
		List<String> path = new ArrayList<>(List.of("name"));
		FieldViolation violation = new FieldViolation(path, "must not be blank");
		path.add("more");

		assertThat(violation.path()).containsExactly("name");
		assertThat(violation.field()).isEqualTo("name");
		assertThat(new FieldViolation(List.of(), "whole body").field()).isEmpty();
	}
}
