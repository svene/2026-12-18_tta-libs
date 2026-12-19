package io.github.svene.tta.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.svene.tta.validation.FieldViolation;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ProblemTest {

	enum ShopProblem implements ProblemType {
		TABLE_NOT_OCCUPIED;

		@Override
		public int status() {
			return 409;
		}

		@Override
		public URI uri(String base) {
			return ProblemType.uri(base, "table-not-occupied");
		}

		@Override
		public String title() {
			return "Table not occupied";
		}
	}

	@Test
	void theGenericTypeIsInvalidInput() {
		assertThat(ProblemType.INVALID_INPUT.status()).isEqualTo(400);
		assertThat(ProblemType.INVALID_INPUT.title()).isEqualTo("Invalid input");
		assertThat(ProblemType.INVALID_INPUT.uri("https://example.org/problems"))
			.isEqualTo(URI.create("https://example.org/problems/invalid-input"));
		assertThat(ProblemType.INVALID_INPUT.uri("https://example.org/problems/"))
			.isEqualTo(URI.create("https://example.org/problems/invalid-input"));
	}

	@Test
	void aProjectEnumIsAProblemType() {
		ProblemType type = ShopProblem.TABLE_NOT_OCCUPIED;
		assertThat(type.uri("urn:shop:")).isEqualTo(URI.create("urn:shop:/table-not-occupied"));
		assertThat(type.uri("https://shop.example/problems/"))
			.isEqualTo(URI.create("https://shop.example/problems/table-not-occupied"));
	}

	@Test
	void pointersAreUriFragmentsWithEscapes() {
		assertThat(ProblemResponse.pointer(List.of())).isEqualTo("#");
		assertThat(ProblemResponse.pointer(List.of("items", "1", "quantity"))).isEqualTo("#/items/1/quantity");
		assertThat(ProblemResponse.pointer(List.of("a/b", "c~d"))).isEqualTo("#/a~1b/c~0d");
	}

	@Test
	void errorsAreSortedByPointerThenDetail() {
		assertThat(ProblemResponse.errors(List.of(
			new FieldViolation(List.of("persons"), "must be a number"),
			new FieldViolation(List.of("name"), "size must be between 1 and 50"),
			new FieldViolation(List.of("name"), "must not be blank"))))
			.containsExactly(
				new ProblemDetail.Error("must not be blank", "#/name"),
				new ProblemDetail.Error("size must be between 1 and 50", "#/name"),
				new ProblemDetail.Error("must be a number", "#/persons"));
	}

	@Test
	void serializesAsProblemDetails() throws Exception {
		ProblemDetail body = new ProblemDetail(URI.create("https://example.org/problems/invalid-input"), "Invalid input",
			400, null, null, Map.of("errors", List.of(new ProblemDetail.Error("must not be blank", "#/name"))));

		assertThat(new ObjectMapper().writeValueAsString(body)).isEqualTo(
			"{\"type\":\"https://example.org/problems/invalid-input\",\"title\":\"Invalid input\",\"status\":400,"
				+ "\"errors\":[{\"detail\":\"must not be blank\",\"pointer\":\"#/name\"}]}");
	}

	@Test
	void anErrorCarriesTheViolationsCodeAndTypedParameters() throws Exception {
		List<ProblemDetail.Error> errors = ProblemResponse.errors(List.of(
			new FieldViolation(List.of("persons"), "must be less than or equal to 2000",
				"jakarta.validation.constraints.Max.message", Map.of("value", 2000L)),
			new FieldViolation(List.of("name"), "must not be blank",
				"jakarta.validation.constraints.NotBlank.message", Map.of())));

		assertThat(new ObjectMapper().writeValueAsString(errors)).isEqualTo(
			"[{\"detail\":\"must not be blank\",\"pointer\":\"#/name\","
				+ "\"code\":\"jakarta.validation.constraints.NotBlank.message\",\"params\":{}},"
				+ "{\"detail\":\"must be less than or equal to 2000\",\"pointer\":\"#/persons\","
				+ "\"code\":\"jakarta.validation.constraints.Max.message\",\"params\":{\"value\":2000}}]");
	}

	@Test
	void theLoggedTextOfAnErrorHasNoCode() {
		assertThat(Map.of("errors", List.of(
			new ProblemDetail.Error("must be less than 9", "#/persons", "Max.message", Map.of("value", 9)))))
			.hasToString("{errors=[Error[detail=must be less than 9, pointer=#/persons]]}");
	}

	@Test
	void anEmptyExtensionMapIsLeftOut() throws Exception {
		ProblemDetail body = new ProblemDetail(URI.create("about:blank"), "Not Found", 404, null, null, Map.of());

		assertThat(new ObjectMapper().writeValueAsString(body))
			.isEqualTo("{\"type\":\"about:blank\",\"title\":\"Not Found\",\"status\":404}");
	}
}
