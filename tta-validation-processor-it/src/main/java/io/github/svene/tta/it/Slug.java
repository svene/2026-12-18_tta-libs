package io.github.svene.tta.it;

/** Converted through its static {@code parse(String)}. */
public record Slug(String value) {

	public static Slug parse(String text) {
		return new Slug(text.toLowerCase(java.util.Locale.ROOT));
	}
}
