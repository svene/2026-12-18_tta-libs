package io.github.svene.tta.i18n;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MessageFormat2Test {

	@Test
	void findsTheVariablesWithTheirFunctions() {
		assertThat(MessageFormat2.parameters("{$a} {$b :number} {$b} {$c :number minimumFractionDigits=$d} {|x| :string}"))
				.isEqualTo(Map.of("a", Set.of(), "b", Set.of("number"), "c", Set.of("number"), "d", Set.of()));
	}

	@Test
	void findsThoseInsideDeclarationsAndVariants() {
		assertThat(MessageFormat2.parameters(
				".input {$n :integer} .local $x = {$y :date} .match $n 0 {{none}} one {{{$a}}} * {{{$n} {$x}}}"))
				.isEqualTo(Map.of("n", Set.of("integer"), "y", Set.of("date"), "a", Set.of()));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "plain", " spaced ", "\\{ \\} \\\\ \\|", "{{}}", " {{ quoted }} ", "{ |lit\\|eral| }", "{42}",
			"{#b}bold{/b} {#br /}", "{#a:b x=1 @c}", "{$x @attr=1 @other}", "{$x :ns:fn a:b=|c|}", "{ $x :number }",
			"{:now}", ".local $x={1} {{{$x}}}", ".input{$x :number}.local $y = {$x}.match $y *{{a}}",
			".input {$a :string} .input {$b :string} .match $a $b x |*| {{1}} x * {{2}} * * {{3}}"})
	void accepts(String message) {
		assertThat(MessageFormat2.parameters(message)).isNotNull();
	}

	@ParameterizedTest
	@ValueSource(strings = {"{", "}", "{}", "{$}", "{$x", "{$x :}", "{$x:number}", "{$x y}", "{x y=1}", "\\a", "{$x :n a=1 a=2}",
			"{$x :n a=}", "{{a}", "{{a}} b", ".foo {$x} {{a}}", ".input {x} {{a}}", ".input {$x}", ".local $x {1} {{a}}",
			".input {$x} .input {$x} {{a}}", ".local $x = {$x} {{a}}", ".local $y = {$x} .input {$x} {{a}}",
			".input {$x :n a=$x} {{a}}", ".match $x * {{a}}", ".input {$x} .match $x * {{a}}", ".input {$x :n} .match * {{a}}",
			".input {$x :n} .match $x 1 {{a}}", ".input {$x :n} .match $x * * {{a}}",
			".input {$x :n} .match $x 1 {{a}} 1 {{b}} * {{c}}", ".input {$x :n} .match $x", "{|a}", "{#b", "{/b /}", "{$x @a b=1}"})
	void rejects(String message) {
		assertThatThrownBy(() -> MessageFormat2.parameters(message)).isInstanceOf(IllegalArgumentException.class);
	}
}
