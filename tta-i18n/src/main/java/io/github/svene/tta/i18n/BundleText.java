package io.github.svene.tta.i18n;

import java.util.regex.Pattern;

/** A message as Bean Validation writes it ({@code {name}} parameters, {@code \} escapes), rewritten in MessageFormat 2. */
final class BundleText {

	private static final Pattern PARAMETER_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

	private BundleText() {
	}

	/** Whether the text has an expression that only the Expression Language (EL) can evaluate. */
	static boolean usesEl(String text) {
		for (int i = 0; i < text.length() - 1; i++) {
			if (text.charAt(i) == '\\') {
				i++;
			} else if (text.startsWith("${", i)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The text in MessageFormat 2.
	 *
	 * @throws IllegalArgumentException if it uses EL or isn't a valid Bean Validation message
	 */
	static String toMessageFormat2(String text) {
		if (usesEl(text)) {
			throw new IllegalArgumentException("it uses EL");
		}
		StringBuilder message = new StringBuilder();
		int i = 0;
		while (i < text.length()) {
			char c = text.charAt(i++);
			switch (c) {
				case '\\' -> {
					boolean escape = i < text.length() && "\\{}$".indexOf(text.charAt(i)) >= 0;
					appendLiteral(message, escape ? text.charAt(i++) : c);
				}
				case '{' -> {
					int end = text.indexOf('}', i);
					String name = end < 0 ? text.substring(i) : text.substring(i, end);
					if (end < 0 || !PARAMETER_NAME.matcher(name).matches()) {
						throw new IllegalArgumentException("{" + name + (end < 0 ? "" : "}") + " is not a parameter");
					}
					message.append("{$").append(name).append('}');
					i = end + 1;
				}
				case '}' -> throw new IllegalArgumentException("a } without its {");
				default -> appendLiteral(message, c);
			}
		}
		// A message that starts with a dot would be read as a declaration such as .input
		return message.toString().stripLeading().startsWith(".") ? "{{" + message + "}}" : message.toString();
	}

	private static void appendLiteral(StringBuilder message, char c) {
		if ("\\{}".indexOf(c) >= 0) {
			message.append('\\');
		}
		message.append(c);
	}
}
