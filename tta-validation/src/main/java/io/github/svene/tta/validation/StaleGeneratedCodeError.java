package io.github.svene.tta.validation;

import java.io.Serial;

/**
 * The code that {@code tta-validation-processor} generated for a {@link DomainValue} record no longer matches the
 * record: the record changed, and the processor did not run again. Its message names the fix.
 *
 * <p>An {@link IncompatibleClassChangeError}, so it is thrown as is from the generated code's static initializer,
 * not wrapped in an {@link ExceptionInInitializerError}.
 */
public final class StaleGeneratedCodeError extends IncompatibleClassChangeError {

	@Serial
	private static final long serialVersionUID = 1L;

	/**
	 * @param message what was generated for what, and how to fix it
	 */
	public StaleGeneratedCodeError(String message) {
		super(message);
	}
}
