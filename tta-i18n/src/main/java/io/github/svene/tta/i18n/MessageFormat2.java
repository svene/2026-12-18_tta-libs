package io.github.svene.tta.i18n;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Checks a message against MessageFormat 2 (Unicode LDML 48, part 9), its syntax and its data model, and finds its
 * parameters: the variables it uses and doesn't declare with {@code .local}.
 */
final class MessageFormat2 {

	private static final int END = -1;

	private final String text;
	private int pos;

	/** Parameter name to the functions it is annotated with, in the order of their first use. */
	private final Map<String, Set<String>> variables = new LinkedHashMap<>();
	private final Set<String> locals = new HashSet<>();
	/** Every variable that a declaration so far declares or uses, none of which can be declared again. */
	private final Set<String> bound = new HashSet<>();
	/** The declared variables that can be selectors, since a function tells how to compare them. */
	private final Set<String> annotated = new HashSet<>();
	/** The variables in the options of the expression read last. */
	private final Set<String> optionVariables = new HashSet<>();
	private final List<FunctionCall> functionCalls = new ArrayList<>();

	private MessageFormat2(String text) {
		this.text = text;
	}

	/**
	 * The message's parameters, each with the names of the functions that annotate it, such as {@code number}.
	 *
	 * @throws IllegalArgumentException if the message is not valid
	 */
	static Map<String, Set<String>> parameters(String message) {
		MessageFormat2 parser = new MessageFormat2(message);
		parser.message();
		parser.variables.keySet().removeAll(parser.locals);
		return parser.variables;
	}

	/** A function with its options; the value of an option that is a variable starts with {@code $}. */
	record FunctionCall(String name, Map<String, String> options) {
	}

	/**
	 * Every use of a function in the message.
	 *
	 * @throws IllegalArgumentException if the message is not valid
	 */
	static List<FunctionCall> functionCalls(String message) {
		MessageFormat2 parser = new MessageFormat2(message);
		parser.message();
		return parser.functionCalls;
	}

	private record Expression(String variable, String function) {
	}

	private void message() {
		optionalSpace();
		if (peek() == '.' || text.startsWith("{{", pos)) {
			complexMessage();
		} else {
			pattern();
		}
		if (peek() != END) {
			throw error("unexpected " + Character.toString(peek()) + " (a brace in the text is written \\{ or \\})");
		}
	}

	private void complexMessage() {
		while (true) {
			if (keyword(".input")) {
				inputDeclaration();
			} else if (keyword(".local")) {
				localDeclaration();
			} else {
				break;
			}
			optionalSpace();
		}
		if (keyword(".match")) {
			matcher();
		} else {
			quotedPattern();
		}
		optionalSpace();
	}

	private boolean keyword(String keyword) {
		if (!text.startsWith(keyword, pos)) {
			return false;
		}
		pos += keyword.length();
		return true;
	}

	private void inputDeclaration() {
		optionalSpace();
		int start = pos;
		Set<String> before = Set.copyOf(bound);
		Expression expression = expression();
		if (expression.variable() == null) {
			pos = start;
			throw error(".input needs a variable");
		}
		String name = expression.variable();
		if (before.contains(name) || optionVariables.contains(name)) {
			throw error("$" + name + " is declared after its first use, or twice");
		}
		declare(name, expression);
	}

	private void localDeclaration() {
		requiredSpace();
		String name = variable();
		optionalSpace();
		expect('=');
		optionalSpace();
		Expression expression = expression();
		if (bound.contains(name)) {
			throw error("$" + name + " is declared after its first use, or twice");
		}
		locals.add(name);
		declare(name, expression);
	}

	private void declare(String name, Expression expression) {
		bound.add(name);
		if (expression.function() != null || annotated.contains(expression.variable())) {
			annotated.add(name);
		}
	}

	private void matcher() {
		int selectors = 0;
		boolean space = space();
		while (peek() == '$') {
			if (!space) {
				throw error("expected a space");
			}
			String selector = variable();
			if (!annotated.contains(selector)) {
				throw error("the selector $" + selector + " needs a declaration with a function, such as .input {$"
						+ selector + " :number}");
			}
			selectors++;
			space = space();
		}
		if (selectors == 0) {
			throw error(".match needs a variable");
		}
		if (!space) {
			throw error("expected a space");
		}
		Set<List<String>> variants = new HashSet<>();
		while (peek() != END) {
			List<String> keys = keys();
			if (keys.size() != selectors) {
				throw error("a variant with " + keys.size() + " keys for " + selectors + " selectors");
			}
			if (!variants.add(keys)) {
				throw error("two variants with the same keys");
			}
			quotedPattern();
			optionalSpace();
		}
		if (!variants.contains(Collections.nCopies(selectors, "*"))) {
			throw error(".match needs a variant with only * as keys");
		}
	}

	private List<String> keys() {
		List<String> keys = new ArrayList<>();
		boolean space = true;
		while (peek() != '{' && peek() != END) {
			if (!space) {
				throw error("expected a space");
			}
			if (peek() == '*') {
				pos++;
				keys.add("*");
			} else {
				keys.add("|" + literal());
			}
			space = space();
		}
		return keys;
	}

	private void quotedPattern() {
		if (!keyword("{{")) {
			throw error("expected a pattern in {{ }}");
		}
		pattern();
		if (!keyword("}}")) {
			throw error("expected }} (a brace in the text is written \\{ or \\})");
		}
	}

	private void pattern() {
		while (true) {
			switch (peek()) {
				case END, '}' -> {
					return;
				}
				case '{' -> placeholder();
				case '\\' -> escape();
				case 0 -> throw error("a NUL character");
				default -> next();
			}
		}
	}

	private void escape() {
		pos++;
		if (peek() == END || "\\{|}".indexOf(peek()) < 0) {
			throw error("\\ must be followed by one of \\ { | }");
		}
		pos++;
	}

	private void placeholder() {
		int start = pos;
		pos++;
		optionalSpace();
		if (peek() == '#' || peek() == '/') {
			markup();
		} else {
			pos = start;
			expression();
		}
	}

	private void markup() {
		boolean opens = next() == '#';
		identifier();
		optionsAndAttributes(true);
		if (opens && peek() == '/') {
			pos++;
		}
		expect('}');
	}

	private Expression expression() {
		expect('{');
		optionalSpace();
		optionVariables.clear();
		String variable = null;
		boolean operand = peek() != ':';
		if (peek() == '$') {
			variable = variable();
			use(variable);
		} else if (operand) {
			literal();
		}
		boolean space = space();
		String function = null;
		if (peek() == ':') {
			if (operand && !space) {
				throw error("expected a space");
			}
			pos++;
			function = identifier();
			if (variable != null) {
				variables.get(variable).add(function);
			}
			functionCalls.add(new FunctionCall(function, optionsAndAttributes(true)));
		} else {
			optionsAndAttributes(false, space);
		}
		expect('}');
		return new Expression(variable, function);
	}

	private Map<String, String> optionsAndAttributes(boolean options) {
		return optionsAndAttributes(options, space());
	}

	private Map<String, String> optionsAndAttributes(boolean options, boolean spaceBefore) {
		boolean space = spaceBefore;
		boolean optionsAllowed = options;
		Map<String, String> values = new LinkedHashMap<>();
		while (peek() != '}' && peek() != '/' && peek() != END) {
			if (!space) {
				throw error("expected a space or }");
			}
			if (peek() == '@') {
				pos++;
				identifier();
				optionsAllowed = false;
				space = space();
				if (peek() == '=') {
					pos++;
					optionalSpace();
					literal();
					space = space();
				}
			} else {
				if (!optionsAllowed) {
					throw error("expected }");
				}
				String name = identifier();
				if (values.containsKey(name)) {
					throw error("the option " + name + " occurs twice");
				}
				optionalSpace();
				expect('=');
				optionalSpace();
				if (peek() == '$') {
					String variable = variable();
					optionVariables.add(variable);
					use(variable);
					values.put(name, "$" + variable);
				} else {
					values.put(name, literal());
				}
				space = space();
			}
		}
		return values;
	}

	private void use(String variable) {
		bound.add(variable);
		variables.computeIfAbsent(variable, name -> new HashSet<>());
	}

	private String variable() {
		expect('$');
		return name();
	}

	private String identifier() {
		String name = name();
		if (peek() == ':') {
			pos++;
			return name + ":" + name();
		}
		return name;
	}

	private String name() {
		bidi();
		int start = pos;
		if (!isNameStart(peek())) {
			throw error("expected a name");
		}
		while (isNameChar(peek())) {
			next();
		}
		String name = text.substring(start, pos);
		bidi();
		return name;
	}

	private String literal() {
		if (peek() != '|') {
			int start = pos;
			while (isNameChar(peek())) {
				next();
			}
			if (start == pos) {
				throw error("expected a value");
			}
			return text.substring(start, pos);
		}
		pos++;
		StringBuilder value = new StringBuilder();
		while (peek() != '|') {
			if (peek() == END || peek() == 0) {
				throw error("a | without its closing |");
			}
			if (peek() == '\\') {
				escape();
				value.append(text.charAt(pos - 1));
			} else {
				value.appendCodePoint(next());
			}
		}
		pos++;
		return value.toString();
	}

	private void requiredSpace() {
		if (!space()) {
			throw error("expected a space");
		}
	}

	private void optionalSpace() {
		space();
	}

	/** Skips white space and bidirectional marks; whether there was white space. */
	private boolean space() {
		boolean space = false;
		while (true) {
			bidi();
			if (peek() == END || " \t\r\n\u3000".indexOf(peek()) < 0) {
				return space;
			}
			space = true;
			pos++;
		}
	}

	private void bidi() {
		while (isBidi(peek())) {
			pos++;
		}
	}

	private static boolean isBidi(int c) {
		return c == 0x061C || c == 0x200E || c == 0x200F || c >= 0x2066 && c <= 0x2069;
	}

	private static boolean isNameStart(int c) {
		return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '+' || c == '_'
				|| c > 0xA0 && !isBidi(c) && !Character.isSpaceChar(c)
				&& !(c >= 0xD800 && c <= 0xDFFF) && !(c >= 0xFDD0 && c <= 0xFDEF) && (c & 0xFFFE) != 0xFFFE;
	}

	private static boolean isNameChar(int c) {
		return isNameStart(c) || c >= '0' && c <= '9' || c == '-' || c == '.';
	}

	private int peek() {
		return pos < text.length() ? text.codePointAt(pos) : END;
	}

	private int next() {
		int c = peek();
		pos += Character.charCount(c);
		return c;
	}

	private void expect(char c) {
		if (peek() != c) {
			throw error("expected " + c);
		}
		pos++;
	}

	private IllegalArgumentException error(String problem) {
		return new IllegalArgumentException(problem + ", at character " + (pos + 1));
	}
}
