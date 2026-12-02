package de.firemage.autograder.core.check.comment;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.integrated.ElementUtil;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.MethodHierarchy;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import spoon.processing.AbstractProcessor;
import spoon.reflect.code.CtJavaDoc;
import spoon.reflect.code.CtJavaDocTag;
import spoon.reflect.declaration.CtMethod;
import spoon.reflect.declaration.CtParameter;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@ExecutableCheck(reportedProblems = {
    ProblemType.JAVADOC_MISSING_PARAMETER_TAG,
    ProblemType.JAVADOC_UNKNOWN_PARAMETER_TAG,
    ProblemType.JAVADOC_UNEXPECTED_TAG,
})
public class MethodJavadocCheck extends IntegratedCheck {
    private static final List<CtJavaDocTag.TagType> VALID_TAGS = List.of(
        CtJavaDocTag.TagType.PARAM,
        CtJavaDocTag.TagType.RETURN,
        CtJavaDocTag.TagType.THROWS,
        CtJavaDocTag.TagType.EXCEPTION,
        CtJavaDocTag.TagType.SEE,
        CtJavaDocTag.TagType.UNKNOWN,
        CtJavaDocTag.TagType.DEPRECATED
    );

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        staticAnalysis.processWith(new AbstractProcessor<CtMethod<?>>() {
            @Override
            public void process(CtMethod<?> method) {
                if (method.isPrivate()) {
                    return;
                }

                Optional<CtJavaDoc> javadoc = ElementUtil.getJavadoc(method);
                if (javadoc.isEmpty()) {
                    return;
                }

                checkParameters(method, javadoc.get());
                checkValidTags(javadoc.get());
            }
        });
    }

    private boolean hasTypeParameter(String name, CtMethod<?> method) {
        return method.getFormalCtTypeParameters().stream()
            .anyMatch(param -> name.equals("<" + param.getSimpleName() + ">"));
    }

    private boolean hasParameter(String name, CtMethod<?> method) {
        return method.getParameters().stream().anyMatch(param -> param.getSimpleName().equals(name));
    }

    private static List<String> getParameterTags(CtJavaDoc javadoc) {
        return javadoc.getTags().stream()
            .filter(tag -> tag.getType() == CtJavaDocTag.TagType.PARAM)
            .map(CtJavaDocTag::getParam)
            .map(String::trim)
            .toList();
    }

    private static boolean hasInheritedParameterTag(CtMethod<?> method, int index) {
        for (var entry : MethodHierarchy.getDirectSuperMethods(method)) {
            CtMethod<?> superMethod = entry.getMethod();
            // Javadoc matches inherited parameter documentation by position.
            String superName = superMethod.getParameters().get(index).getSimpleName();
            boolean documented = ElementUtil.getJavadoc(superMethod)
                .map(MethodJavadocCheck::getParameterTags)
                .orElseGet(List::of)
                .contains(superName);
            if (documented || hasInheritedParameterTag(superMethod, index)) {
                return true;
            }
        }
        return false;
    }

    private void checkParameters(CtMethod<?> method, CtJavaDoc javadoc) {
        List<String> paramTags = getParameterTags(javadoc);

        // Unmentioned parameters?
        List<CtParameter<?>> parameters = method.getParameters();
        for (int index = 0; index < parameters.size(); index++) {
            CtParameter<?> param = parameters.get(index);
            if (!paramTags.contains(param.getSimpleName()) && !hasInheritedParameterTag(method, index)) {
                addLocalProblem(
                    javadoc,
                    new LocalizedMessage(
                        "javadoc-method-exp-param-missing",
                        Map.of("param", param.getSimpleName())
                    ),
                    ProblemType.JAVADOC_MISSING_PARAMETER_TAG
                );
            }
        }

        // Non-existing parameters?
        for (String tag : paramTags) {
            if (!hasParameter(tag, method) && !hasTypeParameter(tag, method)) {
                addLocalProblem(
                    javadoc,
                    new LocalizedMessage(
                        "javadoc-method-exp-param-unknown",
                        Map.of("param", tag)
                    ),
                    ProblemType.JAVADOC_UNKNOWN_PARAMETER_TAG
                );
            }
        }
    }

    private void checkValidTags(CtJavaDoc javadoc) {
        for (CtJavaDocTag tag : javadoc.getTags()) {
            if (!VALID_TAGS.contains(tag.getType())) {
                addLocalProblem(
                    javadoc,
                    new LocalizedMessage(
                        "javadoc-unexpected-tag",
                        Map.of("tag", tag.getType().getName())
                    ),
                    ProblemType.JAVADOC_UNEXPECTED_TAG
                );
            }
        }
    }
}
