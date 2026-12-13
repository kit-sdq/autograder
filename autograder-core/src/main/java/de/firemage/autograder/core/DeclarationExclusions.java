package de.firemage.autograder.core;

import de.firemage.autograder.api.DeclarationSelector;
import de.firemage.autograder.core.integrated.ElementUtil;
import de.firemage.autograder.core.integrated.IntegratedInCodeProblem;
import spoon.SpoonException;
import spoon.reflect.declaration.CtConstructor;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtExecutable;
import spoon.reflect.declaration.CtField;
import spoon.reflect.declaration.CtMethod;
import spoon.reflect.declaration.CtParameter;
import spoon.reflect.declaration.CtRecordComponent;
import spoon.reflect.declaration.CtType;
import spoon.reflect.declaration.CtTypeMember;
import spoon.reflect.declaration.CtTypeParameter;
import spoon.reflect.reference.CtTypeReference;

import java.util.Collection;
import java.util.List;

final class DeclarationExclusions {
    private DeclarationExclusions() {}

    static boolean matches(Problem problem, Collection<DeclarationSelector> selectors) {
        if (selectors.isEmpty() || !(problem instanceof IntegratedInCodeProblem integrated)) {
            return false;
        }

        var element = integrated.getElement();
        if (matchesAny(selectors, element)) {
            return true;
        }

        for (CtElement parent : ElementUtil.parents(element)) {
            if (matchesAny(selectors, parent)) {
                return true;
            }
        }

        return false;
    }

    private static boolean matchesAny(Iterable<DeclarationSelector> selectors, CtElement ctElement) {
        for (var selector : selectors) {
            if (matches(selector, ctElement)) {
                return true;
            }
        }

        return false;
    }

    private static boolean matches(DeclarationSelector selector, CtElement ctElement) {
        return switch (ctElement) {
            // A type parameter is a CtType in spoon, but it is not a declaration a selector can name.
            // Otherwise, the selector `T` would exclude every type parameter named `T`.
            case CtTypeParameter _ -> false;
            case CtType<?> ctType -> selector.member() == null && matchesType(ctType, selector.type());
            case CtTypeMember ctTypeMember -> selector.member() != null
                && matchesType(ctTypeMember.getDeclaringType(), selector.type())
                && matchesMember(ctTypeMember, selector.member(), selector.parameters());
            case CtRecordComponent component -> selector.member() != null
                && selector.parameters() == null
                && selector.member().equals(component.getSimpleName())
                && component.getParent() instanceof CtType<?> ctRecord
                && matchesType(ctRecord, selector.type());
            default -> false;
        };
    }

    private static boolean matchesMember(CtTypeMember ctTypeMember, String name, List<String> parameters) {
        return switch (ctTypeMember) {
            // `Post#title`: a field is only selected when there are no parentheses
            case CtField<?> field -> parameters == null && name.equals(field.getSimpleName());
            // Spoon names every constructor "<init>", so compare against the type name instead.
            // `Post#Post` selects all constructors, `Post#Post(String)` selects one.
            case CtConstructor<?> constructor -> name.equals(constructor.getDeclaringType().getSimpleName())
                && matchesParameters(constructor, parameters);
            // `Post#read` selects all overloads, `Post#read()` selects one
            case CtMethod<?> method -> name.equals(method.getSimpleName())
                && matchesParameters(method, parameters);
            // Initializer blocks (simple name "") and nested types (handled by the CtType case)
            // cannot be named. They are still excluded through their enclosing declaration.
            default -> false;
        };
    }

    private static boolean matchesParameterType(String expected, CtTypeReference<?> declared) {
        if (declared == null) {
            return false;
        }
        if (matchesName(expected, declared.getSimpleName(), declared.getQualifiedName())) {
            return true;
        }

        CtTypeReference<?> erasure;
        try {
            erasure = declared.getTypeErasure();
        } catch (SpoonException e) {
            // thrown for type parameters whose declaration cannot be resolved
            //
            // we already checked them by string, and they did not match, therefore
            // we can not match such a type
            return false;
        }
        return matchesName(expected, erasure.getSimpleName(), erasure.getQualifiedName());
    }

    private static boolean matchesParameters(CtExecutable<?> ctExecutable, List<String> expected) {
        // If no parameters were specified, we consider any executable to match
        if (expected == null) {
            return true;
        }

        List<CtParameter<?>> actual = ctExecutable.getParameters();
        if (actual.size() != expected.size()) {
            return false;
        }

        for (int i = 0; i < expected.size(); i++) {
            if (!matchesParameterType(expected.get(i), actual.get(i).getType())) {
                return false;
            }
        }

        return true;
    }

    private static boolean matchesType(CtType<?> ctType, String expectedType) {
        return ctType != null && matchesName(expectedType, ctType.getSimpleName(), ctType.getQualifiedName());
    }

    private static boolean matchesName(String expected, String simpleName, String qualifiedName) {
        // Binary names like `Outer$Inner` (e.g. copied from a stack trace) are treated like `Outer.Inner`
        String expectedCanonical = expected.replace('$', '.');
        if (expectedCanonical.indexOf('.') < 0) {
            return expectedCanonical.equals(simpleName);
        }
        String canonical = qualifiedName.replace('$', '.');
        return canonical.equals(expectedCanonical) || canonical.endsWith("." + expectedCanonical);
    }
}
