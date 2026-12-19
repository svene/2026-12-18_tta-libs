package io.github.svene.tta.http;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.quarkus.runtime.annotations.RegisterForReflection;

import java.net.URI;
import java.util.Map;

/**
 * The body of every error the application answers: RFC 9457 problem details, content type
 * {@code application/problem+json}. Built by {@link ProblemResponse}; a null {@code detail} or {@code instance} and
 * an empty extension map are left out of the JSON.
 *
 * <p>{@code @RegisterForReflection}: Quarkus REST hands a {@code Response} entity to Jackson at run time, so nothing
 * tells a native image to keep the accessors Jackson reads. The jar's Jandex index lets Quarkus find the annotation.
 *
 * @param type       the problem type's URI
 * @param title      the problem type's title
 * @param status     the HTTP status
 * @param detail     an explanation of this occurrence; null for none
 * @param instance   the URI of this occurrence; null for none
 * @param extensions the type's own members, e.g. {@code errors} for invalid input, written at the top level
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@RegisterForReflection
public record ProblemDetail(URI type, String title, int status, String detail, URI instance,
                            @JsonAnyGetter Map<String, Object> extensions) {

	/**
	 * One entry of {@code errors}: a violation's message, a JSON Pointer (URI fragment) to the offending value, and the
	 * Message code with its parameters, from which a UI makes the text in the user's language. Without a code, both
	 * {@code code} and {@code params} are left out of the JSON; with one, {@code params} is always there, if only as
	 * {@code {}}.
	 *
	 * @param detail  the violation's message, in English
	 * @param pointer the JSON Pointer, e.g. {@code #/persons}
	 * @param code    the Message code, e.g. {@code jakarta.validation.constraints.Max.message}; null for none
	 * @param params  the code's parameters, e.g. {@code value: 2000}; null without a code
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	@RegisterForReflection
	public record Error(String detail, String pointer, String code, Map<String, Object> params) {

		/** Keeps {@code params} null exactly when there is no code. */
		public Error {
			params = code == null ? null : params == null ? Map.of() : params;
		}

		/**
		 * An error without a Message code.
		 *
		 * @param detail  the violation's message
		 * @param pointer the JSON Pointer, e.g. {@code #/persons}
		 */
		public Error(String detail, String pointer) {
			this(detail, pointer, null, null);
		}

		/**
		 * The message and the pointer only: {@link ProblemResponse} logs the errors, and a log line has no use for the
		 * code.
		 *
		 * @return e.g. {@code Error[detail=must not be blank, pointer=#/name]}
		 */
		@Override
		public String toString() {
			return "Error[detail=" + detail + ", pointer=" + pointer + "]";
		}
	}
}
