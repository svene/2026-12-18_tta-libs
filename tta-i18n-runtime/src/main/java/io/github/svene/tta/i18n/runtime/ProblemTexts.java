package io.github.svene.tta.i18n.runtime;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Problem details (RFC 9457) with their texts in the User's language, for a browser that only shows text. */
public final class ProblemTexts {

	private ProblemTexts() {
	}

	/**
	 * A copy of the problem with its texts. Each violation of {@code errors} that has a {@code code} gets {@code text}, its
	 * message with its {@code params}. A problem of one of the application's own types gets {@code text} from its type,
	 * which is the Message code of a Business rule, with the problem's members ({@code table}, say) as the parameters.
	 * Without a message for a code, the text is the server's English: {@code detail}, or {@code title}. Every other member
	 * stays as it is; so does a problem of type {@code about:blank}.
	 *
	 * @param problem the members as JSON has them, e.g. from Jackson's {@code ObjectMapper.convertValue}
	 */
	public static Map<String, Object> withTexts(Map<String, ?> problem) {
		Map<String, Object> translated = new LinkedHashMap<>(problem);
		if (problem.get("errors") instanceof List<?> errors) {
			// a stream's toList(), unlike List.copyOf, takes null
			translated.put("errors", errors.stream().map(ProblemTexts::error).toList());
		}
		Object english = problem.get("detail") instanceof String detail ? detail : problem.get("title");
		if (problem.get("type") instanceof String type && !type.equals("about:blank") && english instanceof String text) {
			translated.put("text", Texts.translate(type, problem, text));
		}
		return translated;
	}

	private static Object error(Object each) {
		if (!(each instanceof Map<?, ?> error) || !(error.get("code") instanceof String code)) return each;
		Map<String, Object> translated = members(error);
		Map<String, Object> params = error.get("params") instanceof Map<?, ?> map ? members(map) : Map.of();
		translated.put("text", Texts.translate(code, params, error.get("detail") instanceof String detail ? detail : null));
		return translated;
	}

	private static Map<String, Object> members(Map<?, ?> object) {
		Map<String, Object> members = new LinkedHashMap<>();
		object.forEach((name, value) -> members.put((String) name, value));
		return members;
	}
}
