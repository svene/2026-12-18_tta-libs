package io.github.svene.tta.validation.processor;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/** Compiles sources in memory, with or without the processor, into a directory. */
final class Compiler {

	record Result(boolean success, List<Diagnostic<? extends JavaFileObject>> diagnostics, Path classes,
	              Path generated) {

		List<String> errors() {
			return diagnostics.stream()
				.filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
				.map(d -> d.getLineNumber() + ": " + d.getMessage(Locale.ROOT))
				.toList();
		}

		String generatedSource(String relativePath) {
			try {
				return Files.readString(generated.resolve(relativePath));
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
	}

	private Compiler() {
	}

	static Result compile(Path dir, Map<String, String> sources) {
		return compile(dir, sources, true, List.of());
	}

	/**
	 * @param sources       by qualified class name
	 * @param withProcessor false: {@code -proc:none}, like a tool that compiles only changed files without the processor
	 * @param classpath     more class directories, ahead of the test class path
	 */
	static Result compile(Path dir, Map<String, String> sources, boolean withProcessor, List<Path> classpath) {
		JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
		DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
		try {
			Path classes = Files.createDirectories(dir.resolve("classes"));
			Path generated = Files.createDirectories(dir.resolve("generated"));
			try (StandardJavaFileManager files = javac.getStandardFileManager(diagnostics, Locale.ROOT, null)) {
				files.setLocationFromPaths(StandardLocation.CLASS_OUTPUT, List.of(classes));
				files.setLocationFromPaths(StandardLocation.SOURCE_OUTPUT, List.of(generated));
				List<Path> path = new ArrayList<>(classpath);
				Stream.of(System.getProperty("java.class.path").split(File.pathSeparator)).map(Path::of).forEach(path::add);
				files.setLocationFromPaths(StandardLocation.CLASS_PATH, path);
				List<JavaFileObject> units = sources.entrySet().stream()
					.<JavaFileObject>map(e -> new Source(e.getKey(), e.getValue()))
					.toList();
				List<String> options = new ArrayList<>(List.of("--release", "21", "-parameters"));
				if (!withProcessor) {
					options.add("-proc:none");
				}
				JavaCompiler.CompilationTask task = javac.getTask(null, files, diagnostics, options, null, units);
				if (withProcessor) {
					task.setProcessors(List.of(new DomainValueProcessor()));
				}
				boolean success = task.call();
				return new Result(success, diagnostics.getDiagnostics(), classes, generated);
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static final class Source extends SimpleJavaFileObject {
		private final String code;

		Source(String className, String code) {
			super(URI.create("string:///" + className.replace('.', '/') + Kind.SOURCE.extension), Kind.SOURCE);
			this.code = code;
		}

		@Override
		public CharSequence getCharContent(boolean ignoreEncodingErrors) {
			return code;
		}
	}
}
