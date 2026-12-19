package io.github.svene.tta.i18n;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BundleTextTest {

	/** Text with EL, or with what is left of it after a typo: Azerbaijani has one ${ without its $. */
	static final String EL = "(?s).*(\\$\\{|\\{[^}]*\\?).*";

	@Test
	void aParameterBecomesAVariable() {
		assertThat(BundleText.toMessageFormat2("between {min} and {max}")).isEqualTo("between {$min} and {$max}");
	}

	@Test
	void escapesAreKept() {
		assertThat(BundleText.toMessageFormat2("\\{a\\} \\$ \\\\ c:\\d $5")).isEqualTo("\\{a\\} $ \\\\ c:\\\\d $5");
		assertThat(BundleText.toMessageFormat2("\\${x}")).isEqualTo("${$x}");
	}

	@Test
	void aMessageThatStartsLikeADeclarationIsQuoted() {
		assertThat(BundleText.toMessageFormat2(".input {x}")).isEqualTo("{{.input {$x}}}");
	}

	@ParameterizedTest
	@ValueSource(strings = {"${validatedValue}", "{a.b}", "{inclusive == true ? 'x' : ''}", "{min", "max}", "{}"})
	void anythingElseInBracesIsRejected(String text) {
		assertThatThrownBy(() -> BundleText.toMessageFormat2(text)).isInstanceOf(IllegalArgumentException.class);
	}
}
