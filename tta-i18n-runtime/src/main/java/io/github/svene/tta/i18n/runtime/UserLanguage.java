package io.github.svene.tta.i18n.runtime;

/** The User's language, as {@link Languages#choose} found it: which Message catalog they read, and how numbers and dates look. */
public final class UserLanguage {

	private final Languages languages;
	private final String language;
	private final String formatTag;

	UserLanguage(Languages languages, String language, String formatTag) {
		this.languages = languages;
		this.language = language;
		this.formatTag = formatTag;
	}

	/** The tag of the Message catalog, one of {@link Languages#tags()}. It is also the {@code <html lang>}. */
	public String language() {
		return language;
	}

	/**
	 * The tag that numbers and dates are formatted with: {@link #language()}, with the region of the browser's language
	 * where that has one, {@code de-CH} for {@code de}.
	 */
	public String formatTag() {
		return formatTag;
	}

	Translator translator() {
		return languages.translator(this);
	}

	@Override
	public String toString() {
		return language + " (" + formatTag + ")";
	}
}
