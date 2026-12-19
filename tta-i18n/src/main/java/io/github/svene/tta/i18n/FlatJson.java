package io.github.svene.tta.i18n;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Reads and writes a message file: one flat JSON object, Message code to message. */
final class FlatJson {

	private final String text;
	private int pos;

	private FlatJson(String text) {
		this.text = text;
	}

	/** The file's entries in their order. Anything but a flat object of strings, or a code given twice, is an error. */
	static Map<String, String> read(Path file) throws IOException {
		try {
			return parse(Files.readString(file));
		} catch (CharacterCodingException e) {
			throw new IllegalArgumentException(file + " is not UTF-8", e);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException(file + ": " + e.getMessage(), e);
		}
	}

	static void write(Path file, Map<String, String> messages) throws IOException {
		Files.createDirectories(file.toAbsolutePath().getParent());
		Files.writeString(file, format(messages));
	}

	static String format(Map<String, String> messages) {
		StringBuilder json = new StringBuilder("{");
		String separator = "\n";
		for (Map.Entry<String, String> message : messages.entrySet()) {
			json.append(separator).append('\t').append(quote(message.getKey())).append(": ").append(quote(message.getValue()));
			separator = ",\n";
		}
		return json.append(messages.isEmpty() ? "}\n" : "\n}\n").toString();
	}

	/** A JSON string literal, which is a TypeScript one too. */
	static String quote(String value) {
		StringBuilder quoted = new StringBuilder("\"");
		for (char c : value.toCharArray()) {
			switch (c) {
				case '"' -> quoted.append("\\\"");
				case '\\' -> quoted.append("\\\\");
				case '\n' -> quoted.append("\\n");
				case '\r' -> quoted.append("\\r");
				case '\t' -> quoted.append("\\t");
				default -> {
					if (c < ' ') {
						quoted.append("\\u%04x".formatted((int) c));
					} else {
						quoted.append(c);
					}
				}
			}
		}
		return quoted.append('"').toString();
	}

	static Map<String, String> parse(String json) {
		return new FlatJson(json).object();
	}

	private Map<String, String> object() {
		Map<String, String> entries = new LinkedHashMap<>();
		expect('{');
		if (peek() == '}') {
			pos++;
		} else {
			do {
				String code = string("a Message code");
				expect(':');
				if (entries.put(code, string("a message, as a string, for " + code)) != null) {
					throw error("the code " + code + " occurs twice");
				}
			} while (more());
		}
		if (peek() != 0) {
			throw error("text after the closing brace");
		}
		return entries;
	}

	private boolean more() {
		if (peek() == ',') {
			pos++;
			return true;
		}
		expect('}');
		return false;
	}

	private String string(String what) {
		if (peek() != '"') {
			throw error("expected " + what);
		}
		pos++;
		StringBuilder value = new StringBuilder();
		while (pos < text.length()) {
			char c = text.charAt(pos++);
			if (c == '"') {
				return value.toString();
			}
			if (c < ' ') {
				pos--;
				throw error("a line break or control character in a string");
			}
			value.append(c == '\\' ? escape() : c);
		}
		throw error("a string without its closing quote");
	}

	private char escape() {
		char c = pos < text.length() ? text.charAt(pos++) : 0;
		return switch (c) {
			case '"', '\\', '/' -> c;
			case 'b' -> '\b';
			case 'f' -> '\f';
			case 'n' -> '\n';
			case 'r' -> '\r';
			case 't' -> '\t';
			case 'u' -> {
				String hex = text.substring(pos, Math.min(pos + 4, text.length()));
				if (!hex.matches("[0-9a-fA-F]{4}")) {
					throw error("an invalid \\u escape");
				}
				pos += 4;
				yield (char) Integer.parseInt(hex, 16);
			}
			default -> throw error("an invalid escape");
		};
	}

	private void expect(char c) {
		if (peek() != c) {
			throw error("expected " + c);
		}
		pos++;
	}

	/** The next character after white space, or 0 at the end. */
	private char peek() {
		while (pos < text.length() && " \t\r\n".indexOf(text.charAt(pos)) >= 0) {
			pos++;
		}
		return pos < text.length() ? text.charAt(pos) : 0;
	}

	private IllegalArgumentException error(String problem) {
		long line = text.substring(0, Math.min(pos, text.length())).chars().filter(c -> c == '\n').count() + 1;
		return new IllegalArgumentException("invalid message file, line " + line + ": " + problem);
	}
}
