package de.firemage.autograder.core.check.comment;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.integrated.ElementUtil;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import de.firemage.autograder.core.integrated.TypeUtil;
import spoon.javadoc.api.StandardJavadocTagType;
import spoon.javadoc.api.elements.JavadocBlockTag;
import spoon.javadoc.api.elements.JavadocReference;
import spoon.processing.AbstractProcessor;
import spoon.reflect.code.CtJavaDoc;
import spoon.reflect.declaration.CtExecutable;
import spoon.reflect.declaration.CtMethod;
import spoon.reflect.reference.CtTypeReference;

import java.util.Map;

@ExecutableCheck(reportedProblems = { ProblemType.DOCUMENTED_EXCEPTION_NOT_THROWN })
public class DocumentedExceptionNotThrown extends IntegratedCheck {
    private static boolean isCheckedException(CtTypeReference<?> type) {
        return TypeUtil.isSubtypeOf(type, Throwable.class)
            && !TypeUtil.isSubtypeOf(type, RuntimeException.class)
            && !TypeUtil.isSubtypeOf(type, Error.class);
    }

    private void checkJavadoc(CtExecutable<?> method, CtJavaDoc javadoc) {
        for (var element : ElementUtil.parseJavadoc(javadoc)) {
            if (!(element instanceof JavadocBlockTag tag)
                || (tag.getTagType() != StandardJavadocTagType.THROWS && tag.getTagType() != StandardJavadocTagType.EXCEPTION)
                || !(tag.getArgument(JavadocReference.class).map(JavadocReference::getReference).orElse(null)
                    instanceof CtTypeReference<?> documented)
                || !isCheckedException(documented)) {
                continue;
            }

            // A declaration can cover a more specific tag, or throw a subtype of a documented exception.
            boolean covered = method.getThrownTypes().stream()
                .filter(DocumentedExceptionNotThrown::isCheckedException)
                .anyMatch(declared -> documented.isSubtypeOf(declared) || declared.isSubtypeOf(documented));
            if (!covered) {
                this.addLocalProblem(
                    javadoc,
                    new LocalizedMessage("javadoc-documented-exception-not-thrown", Map.of("exception", documented.getQualifiedName())),
                    ProblemType.DOCUMENTED_EXCEPTION_NOT_THROWN
                );
            }
        }
    }

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        staticAnalysis.processWith(new AbstractProcessor<CtMethod<?>>() {
            @Override
            public void process(CtMethod<?> method) {
                if (!method.isImplicit() && method.getPosition().isValidPosition()) {
                    ElementUtil.getJavadoc(method).ifPresent(javadoc -> checkJavadoc(method, javadoc));
                }
            }
        });
    }
}
