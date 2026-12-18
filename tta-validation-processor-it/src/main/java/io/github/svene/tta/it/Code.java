package io.github.svene.tta.it;

/** Converted through its static {@code valueOf(String)}, package-private. */
record Code(String value) {

	static Code valueOf(String text) {
		return new Code(text.toUpperCase(java.util.Locale.ROOT));
	}
}
