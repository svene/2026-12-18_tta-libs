package io.github.svene.tta.http;

import io.github.svene.tta.validation.FieldViolation;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.ConfigProvider;
import org.jboss.logging.Logger;

import java.net.URI;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The error branch of every Receiver of the JSON API and of every Action of the view-model module: logs the event at
 * WARN on the Receiver's logger, then answers {@link ProblemDetail problem details} with the type's status. The only
 * class that builds an error response of those modules; {@link #aboutBlank} is also the body of the application's
 * global mappers. The types' URIs are under the configuration property {@code problem.base-uri}.
 */
public final class ProblemResponse {

	/** The content type of problem details. */
	public static final String MEDIA_TYPE = "application/problem+json";

	private static final Comparator<ProblemDetail.Error> ORDER =
		Comparator.comparing(ProblemDetail.Error::pointer).thenComparing(ProblemDetail.Error::detail);

	private ProblemResponse() {
	}

	/**
	 * A 400 of the type {@code invalid-input}, one {@code errors} entry per violation, sorted by pointer, then detail.
	 *
	 * @param log        the Receiver's logger, so the log line keeps the Receiver's category
	 * @param event      the Receiver's {@code <OP>_INVALID} event, e.g. {@code RESERVATION_INVALID}, or an Action's
	 *                   {@code <OP>_FORM_INVALID}
	 * @param violations every violation
	 * @return the response
	 */
	public static Response invalidInput(Logger log, String event, List<FieldViolation> violations) {
		return of(log, event, ProblemType.INVALID_INPUT, Map.of("errors", errors(violations)));
	}

	/**
	 * A problem of one of the application's own types, e.g. a Business rule's 409 with the rule's data.
	 *
	 * @param log        the Receiver's logger
	 * @param event      the event to log
	 * @param type       the problem type
	 * @param extensions the type's own members, written at the top level of the body
	 * @return the response
	 */
	public static Response of(Logger log, String event, ProblemType type, Map<String, Object> extensions) {
		log.warnf("%s %s", event, extensions);
		ProblemDetail body = new ProblemDetail(type.uri(baseUri()), type.title(), type.status(), null, null, extensions);
		return Response.status(type.status()).type(MEDIA_TYPE).entity(body).build();
	}

	/**
	 * An error whose status says it all ({@code 404}, {@code 405}, {@code 406}, {@code 415}, {@code 500}, ...): the type
	 * {@code about:blank}, the reason phrase as title, no detail. Not logged here: the caller decides.
	 *
	 * @param status the status
	 * @return the response
	 */
	public static Response aboutBlank(Response.StatusType status) {
		ProblemDetail body = new ProblemDetail(URI.create("about:blank"), status.getReasonPhrase(),
			status.getStatusCode(), null, null, Map.of());
		return Response.status(status.getStatusCode()).type(MEDIA_TYPE).entity(body).build();
	}

	/** The {@code errors} of invalid input, sorted by pointer, then detail. */
	static List<ProblemDetail.Error> errors(List<FieldViolation> violations) {
		return violations.stream()
			.map(v -> new ProblemDetail.Error(v.message(), pointer(v.path()), v.code(), v.params()))
			.sorted(ORDER)
			.toList();
	}

	/** A JSON Pointer in URI-fragment form: {@code #/persons}, {@code #/items/1/quantity}, {@code #} for the whole body. */
	static String pointer(List<String> path) {
		StringBuilder pointer = new StringBuilder("#");
		for (String node : path) {
			pointer.append('/').append(node.replace("~", "~0").replace("/", "~1"));
		}
		return pointer.toString();
	}

	private static String baseUri() {
		return ConfigProvider.getConfig().getValue("problem.base-uri", String.class);
	}
}
