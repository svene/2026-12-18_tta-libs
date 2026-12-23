package io.github.svene.tta.i18n.runtime;

import com.ibm.icu.text.LocaleDisplayNames;
import com.ibm.icu.util.ULocale;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The texts, numbers and times of the templates, in the User's language. A template names its own texts through the
 * generated {@code Msg}, which checks the code and its parameters; {@link #translate} is for codes that come as data.
 * All of it is plain text, never HTML.
 * <p>
 * The language is the one of the request being answered, so this works only inside {@link #in}.
 */
public final class Texts {

	private static final ScopedValue<UserLanguage> LANGUAGE = ScopedValue.newInstance();

	private Texts() {
	}

	/** Runs {@code action}, such as a template, in the language. A thread that the action starts does not have it. */
	public static <T> T in(UserLanguage language, Supplier<T> action) {
		return ScopedValue.where(LANGUAGE, language).call(action::get);
	}

	/** Called by {@code Msg}: the text of a code with its parameters, each a name followed by its value. */
	public static String text(String code, Object... parameters) {
		Map<String, Object> params = new HashMap<>();
		for (int i = 0; i < parameters.length; i += 2) params.put((String) parameters[i], parameters[i + 1]);
		return translate(code, params, null);
	}

	/**
	 * The text of a code that comes as data, such as a violation's.
	 *
	 * @param english the text if there is no message for the code; if it is null, the text is the code
	 */
	public static String translate(String code, Map<String, ?> params, String english) {
		return language().translator().translate(code, params, english);
	}

	/** {@code 1234} as "1,234", or as the User's language writes it. */
	public static String formatNumber(Number n) {
		return language().translator().formatNumber(n);
	}

	/** An ISO 8601 instant as a date. The time zone is the server's: a request does not say the User's. */
	public static String formatDate(String iso) {
		return language().translator().formatDate(iso);
	}

	/** An ISO 8601 instant as a time of day, "7:04:12 PM", in the server's time zone. */
	public static String formatTime(String iso) {
		return language().translator().formatTime(iso);
	}

	/** The tag of the language the request is answered in. */
	public static String shownLanguage() {
		return language().language();
	}

	/** A language's name in that language: "Deutsch", "français". */
	public static String languageName(String tag) {
		return LocaleDisplayNames.getInstance(ULocale.forLanguageTag(tag), LocaleDisplayNames.DialectHandling.DIALECT_NAMES)
			.localeDisplayName(tag);
	}

	private static UserLanguage language() {
		if (!LANGUAGE.isBound()) throw new IllegalStateException("no language: texts are only for what Texts.in(...) runs");
		return LANGUAGE.get();
	}
}
