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
	 * One entry of {@code errors}: a violation's message and a JSON Pointer (URI fragment) to the offending value.
	 *
	 * @param detail  the violation's message
	 * @param pointer the JSON Pointer, e.g. {@code #/persons}
	 */
	@RegisterForReflection
	public record Error(String detail, String pointer) {
	}
}
