package de.firemage.autograder.core;

import de.firemage.autograder.api.DeclarationSelector;
import de.firemage.autograder.core.integrated.IntegratedInCodeProblem;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtField;
import spoon.reflect.declaration.CtMethod;
import spoon.reflect.declaration.CtType;
import spoon.reflect.declaration.CtTypeMember;
import spoon.reflect.reference.CtTypeReference;

import java.util.Collection;

final class DeclarationExclusions {
    private DeclarationExclusions() {}

    static boolean matches(Problem problem, Collection<DeclarationSelector> selectors) {
        return problem instanceof IntegratedInCodeProblem integrated
            && selectors.stream().anyMatch(selector -> matches(selector, integrated.getElement()));
    }

    private static boolean matches(DeclarationSelector selector, CtElement element) {
        CtType<?> type = switch (element) {
            case CtType<?> declaration -> declaration;
            case CtTypeMember member -> member.getDeclaringType();
            default -> null;
        };
        if (type == null || !matchesName(selector.type(), type.getSimpleName(), type.getQualifiedName())) {
            return false;
        }
        if (selector.member() == null) {
            return true;
        }
        if (selector.parameters() == null) {
            return element instanceof CtField<?> field && selector.member().equals(field.getSimpleName());
        }
        if (!(element instanceof CtMethod<?> method) || !selector.member().equals(method.getSimpleName())
            || selector.parameters().size() != method.getParameters().size()) {
            return false;
        }
        for (int i = 0; i < selector.parameters().size(); i++) {
            CtTypeReference<?> parameter = method.getParameters().get(i).getType().getTypeErasure();
            if (!matchesName(selector.parameters().get(i), parameter.getSimpleName(), parameter.getQualifiedName())) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesName(String expected, String simpleName, String qualifiedName) {
        return expected.indexOf('.') < 0
            ? expected.equals(simpleName)
            : expected.equals(qualifiedName) || expected.equals(qualifiedName.replace('$', '.'));
    }
}
