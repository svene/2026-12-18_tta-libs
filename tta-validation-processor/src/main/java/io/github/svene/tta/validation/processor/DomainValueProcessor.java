package io.github.svene.tta.validation.processor;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.RecordComponentElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;
import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * For each {@code @DomainValue} record {@code Xxx}, generates in the record's package the sealed {@code ParsedXxx}
 * and the package-private {@code XxxConstraints} (see {@link Generator}). It checks the record and its
 * {@code @TextForm} constructor first, and reports a mistake as a compile error on the element at fault.
 *
 * <p>Even with an error it generates both types, with bodies that throw, so the record's references to them still
 * resolve, and javac reports only the processor's error, without a {@code cannot find symbol} for each of them.
 */
@SupportedAnnotationTypes({DomainValueProcessor.DOMAIN_VALUE, DomainValueProcessor.TEXT_FORM})
public final class DomainValueProcessor extends AbstractProcessor {

	static final String DOMAIN_VALUE = "io.github.svene.tta.validation.DomainValue";
	static final String TEXT_FORM = "io.github.svene.tta.validation.TextForm";

	@Override
	public SourceVersion getSupportedSourceVersion() {
		return SourceVersion.latestSupported();
	}

	@Override
	public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
		TypeElement domainValue = processingEnv.getElementUtils().getTypeElement(DOMAIN_VALUE);
		TypeElement textForm = processingEnv.getElementUtils().getTypeElement(TEXT_FORM);
		if (textForm != null) {
			for (Element constructor : round.getElementsAnnotatedWith(textForm)) {
				if (!hasAnnotation(constructor.getEnclosingElement(), DOMAIN_VALUE)) {
					error(constructor, "@TextForm goes on a constructor of a @DomainValue record");
				}
			}
		}
		if (domainValue != null) {
			for (Element element : round.getElementsAnnotatedWith(domainValue)) {
				process(element);
			}
		}
		return false;
	}

	private void process(Element element) {
		if (element.getKind() != ElementKind.RECORD) {
			error(element, "@DomainValue goes on a record, not on a " + element.getKind().toString().toLowerCase(java.util.Locale.ROOT));
			return;
		}
		TypeElement record = (TypeElement) element;
		if (!(record.getEnclosingElement() instanceof PackageElement pkg)) {
			error(record, "@DomainValue goes on a top-level record: ParsedXxx and XxxConstraints are generated next to it");
			return;
		}
		if (!record.getTypeParameters().isEmpty()) {
			error(record, "a @DomainValue record cannot be generic");
			return;
		}
		String parsed = "Parsed" + record.getSimpleName();
		boolean implementsParsed = implementsParsed(record, pkg, parsed);
		if (!implementsParsed) {
			error(record, "a @DomainValue record implements its generated sealed interface: add 'implements " + parsed + "'");
		}
		List<? extends RecordComponentElement> components = record.getRecordComponents();
		TextForm text = textForm(record, components);
		Generator generator = new Generator(pkg.getQualifiedName().toString(), record, components, implementsParsed, text,
			processingEnv.getTypeUtils());
		write(generator.packageName(), parsed, generator.parsedInterface(), record);
		write(generator.packageName(), record.getSimpleName() + "Constraints", generator.constraints(), record);
	}

	/**
	 * The record's {@code @TextForm} constructor, checked against the components.
	 *
	 * @return null if there is none; {@link TextForm#valid()} false if it is wrong (errors are reported)
	 */
	private TextForm textForm(TypeElement record, List<? extends RecordComponentElement> components) {
		List<ExecutableElement> marked = ElementFilter.constructorsIn(record.getEnclosedElements()).stream()
			.filter(c -> hasAnnotation(c, TEXT_FORM))
			.toList();
		if (marked.isEmpty()) {
			return null;
		}
		boolean valid = true;
		for (ExecutableElement extra : marked.subList(1, marked.size())) {
			error(extra, "only one @TextForm constructor per record");
			valid = false;
		}
		ExecutableElement constructor = marked.getFirst();
		List<? extends VariableElement> params = constructor.getParameters();
		if (params.size() != components.size()) {
			error(constructor, "@TextForm needs one String per component (" + components.size() + "), found " + params.size());
			return new TextForm(parameters(params), List.of(), false);
		}
		TextConversions conversions = new TextConversions(processingEnv.getElementUtils(), processingEnv.getTypeUtils());
		List<String> converted = new ArrayList<>();
		for (int i = 0; i < params.size(); i++) {
			VariableElement param = params.get(i);
			RecordComponentElement component = components.get(i);
			if (!TypeNames.of(param.asType()).equals("java.lang.String")) {
				error(param, "@TextForm parameter '" + param.getSimpleName() + "' must be a String, not "
					+ TypeNames.of(param.asType()));
				valid = false;
			}
			if (!param.getSimpleName().contentEquals(component.getSimpleName())) {
				error(param, "@TextForm parameter " + (i + 1) + " is '" + param.getSimpleName() + "', the component is '"
					+ component.getSimpleName() + "'");
				valid = false;
			}
			String name = component.getSimpleName().toString();
			var expression = conversions.expression(component.asType(), name, record);
			if (expression.isEmpty()) {
				error(component, "no text conversion for " + TypeNames.of(component.asType()) + " of '" + name
					+ "' (@TextForm); supported: " + TextConversions.SUPPORTED);
				valid = false;
			}
			converted.add(expression.orElse(null));
		}
		return new TextForm(parameters(params), converted, valid);
	}

	/** Whether the record implements {@code parsed}, which may not exist yet: then javac has it as an error type. */
	private boolean implementsParsed(TypeElement record, PackageElement pkg, String parsed) {
		String qualified = pkg.isUnnamed() ? parsed : pkg.getQualifiedName() + "." + parsed;
		for (TypeMirror type : record.getInterfaces()) {
			if (type.getKind() == TypeKind.ERROR) {
				String name = type.toString();
				if (name.equals(parsed) || name.equals(qualified)) {
					return true;
				}
			} else if (type instanceof DeclaredType declared
				&& ((TypeElement) declared.asElement()).getQualifiedName().contentEquals(qualified)) {
				return true;
			}
		}
		return false;
	}

	private static boolean hasAnnotation(Element element, String annotation) {
		return element != null && element.getAnnotationMirrors().stream()
			.anyMatch(m -> ((TypeElement) m.getAnnotationType().asElement()).getQualifiedName().contentEquals(annotation));
	}

	private void write(String pkg, String simpleName, String source, TypeElement origin) {
		String name = pkg.isEmpty() ? simpleName : pkg + "." + simpleName;
		try (Writer writer = processingEnv.getFiler().createSourceFile(name, origin).openWriter()) {
			writer.write(source);
		} catch (IOException e) {
			error(origin, "cannot write " + name + ": " + e.getMessage());
		}
	}

	private void error(Element element, String message) {
		processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, message, element);
	}

	/** Each parameter as its type and name, e.g. {@code java.lang.String name}. */
	private static List<String> parameters(List<? extends VariableElement> params) {
		return params.stream().map(p -> TypeNames.of(p.asType()) + " " + p.getSimpleName()).toList();
	}

	/**
	 * The checked {@code @TextForm} constructor.
	 *
	 * @param parameters  its parameters, as declared ({@code type name}): the text methods take the same, so the
	 *                    record's {@code parse} delegate still compiles when the constructor is wrong
	 * @param conversions per component, the expression that converts its text; null where there is none
	 * @param valid       false if an error was reported: the generated text methods then only throw
	 */
	record TextForm(List<String> parameters, List<String> conversions, boolean valid) {
	}
}
