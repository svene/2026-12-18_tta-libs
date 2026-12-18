package io.github.svene.tta.http;

import java.net.URI;

/**
 * A problem type of the application. A client switches on the type's URI, never on text, so a URI never changes once
 * published; no page needs to exist at it. Errors whose status says it all (404, 405, 500) use {@code about:blank}
 * instead, through {@link ProblemResponse#aboutBlank}.
 *
 * <p>The library brings the generic {@link #INVALID_INPUT}. A project keeps its Business rules' problems in its own enum:
 * <pre>{@code
 * public enum ShopProblem implements ProblemType {
 *     TABLE_NOT_OCCUPIED(409, "table-not-occupied", "Table not occupied");
 *
 *     private final int status;
 *     private final String slug;
 *     private final String title;
 *
 *     ShopProblem(int status, String slug, String title) {
 *         this.status = status;
 *         this.slug = slug;
 *         this.title = title;
 *     }
 *
 *     public int status() { return status; }
 *     public URI uri(String base) { return ProblemType.uri(base, slug); }
 *     public String title() { return title; }
 * }
 * }</pre>
 */
public interface ProblemType {

	/** A 400: the input did not parse; the body lists every violation under {@code errors}. */
	ProblemType INVALID_INPUT = Generic.INVALID_INPUT;

	/**
	 * The HTTP status of every problem of this type.
	 *
	 * @return the status, e.g. 409 for a Business rule
	 */
	int status();

	/**
	 * The type's URI, under the configured base ({@code problem.base-uri}).
	 *
	 * @param base the configured base, with or without a trailing slash
	 * @return the URI, e.g. {@code https://example.org/problems/invalid-input}
	 */
	URI uri(String base);

	/**
	 * The type's title, the same for every occurrence.
	 *
	 * @return the title, e.g. {@code Invalid input}
	 */
	String title();

	/**
	 * The URI of a type named {@code slug} under {@code base}, for implementations of {@link #uri(String)}.
	 *
	 * @param base the configured base, with or without a trailing slash
	 * @param slug the type's name, e.g. {@code table-not-occupied}
	 * @return {@code base/slug}
	 */
	static URI uri(String base, String slug) {
		return URI.create(base.endsWith("/") ? base + slug : base + "/" + slug);
	}

	/** The problem types of the library itself. */
	enum Generic implements ProblemType {
		/** See {@link ProblemType#INVALID_INPUT}. */
		INVALID_INPUT(400, "invalid-input", "Invalid input");

		private final int status;
		private final String slug;
		private final String title;

		Generic(int status, String slug, String title) {
			this.status = status;
			this.slug = slug;
			this.title = title;
		}

		@Override
		public int status() {
			return status;
		}

		@Override
		public URI uri(String base) {
			return ProblemType.uri(base, slug);
		}

		@Override
		public String title() {
			return title;
		}
	}
}
