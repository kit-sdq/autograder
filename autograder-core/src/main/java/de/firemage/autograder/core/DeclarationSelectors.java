package de.firemage.autograder.core;

import de.firemage.autograder.api.DeclarationSelector;
import de.firemage.autograder.core.integrated.ElementUtil;
import spoon.reflect.declaration.CtConstructor;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtExecutable;
import spoon.reflect.declaration.CtField;
import spoon.reflect.declaration.CtMethod;
import spoon.reflect.declaration.CtParameter;
import spoon.reflect.declaration.CtRecordComponent;
import spoon.reflect.declaration.CtType;
import spoon.reflect.declaration.CtTypeParameter;
import spoon.reflect.reference.CtArrayTypeReference;
import spoon.reflect.reference.CtTypeParameterReference;
import spoon.reflect.reference.CtTypeReference;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Derives the most precise {@link DeclarationSelector} that excludes a given element.
 *
 * <p>The selector names the closest declaration (itself or a parent) that can be named:
 * a method or constructor with its full parameter list, a field, enum constant or record component, or a type.
 * Lambdas, initializer blocks and local or anonymous classes can not be named, so their enclosing declaration
 * is selected instead.
 *
 * <p>Type names never contain the package (the package of a submission is not fixed),
 * nested types are written as {@code Outer.Inner}.
 */
public final class DeclarationSelectors {
    private DeclarationSelectors() {
    }

    /**
     * Returns the selector for the closest declaration that can be named,
     * or empty if the element is not inside a type.
     *
     * @param element the element a problem is reported on
     * @return the selector, or empty if there is no declaration that can be named
     */
    public static Optional<DeclarationSelector> forElement(CtElement element) {
        Optional<DeclarationSelector> selector = forDeclaration(element);
        if (selector.isPresent()) {
            return selector;
        }

        for (CtElement parent : ElementUtil.parents(element)) {
            selector = forDeclaration(parent);
            if (selector.isPresent()) {
                return selector;
            }
        }

        return Optional.empty();
    }

    /**
     * Returns the selector naming exactly this element, if it is a declaration that can be named.
     */
    private static Optional<DeclarationSelector> forDeclaration(CtElement element) {
        return switch (element) {
            // a type parameter is a CtType in spoon, but it is not a declaration a selector can name
            case CtTypeParameter _ -> Optional.empty();
            case CtType<?> type -> typeName(type).map(name -> new DeclarationSelector(name, null, null));
            // includes enum constants
            case CtField<?> field -> member(field.getDeclaringType(), field.getSimpleName(), null);
            case CtRecordComponent component -> component.isParentInitialized()
                && component.getParent() instanceof CtType<?> record
                ? member(record, component.getSimpleName(), null)
                : Optional.empty();
            // spoon names every constructor "<init>", a selector uses the name of the type
            case CtConstructor<?> constructor -> parameters(constructor).flatMap(parameters -> member(
                constructor.getDeclaringType(), constructor.getDeclaringType().getSimpleName(), parameters
            ));
            case CtMethod<?> method -> parameters(method).flatMap(parameters -> member(
                method.getDeclaringType(), method.getSimpleName(), parameters
            ));
            default -> Optional.empty();
        };
    }

    private static Optional<DeclarationSelector> member(CtType<?> declaringType, String name, List<String> parameters) {
        return typeName(declaringType).map(type -> new DeclarationSelector(type, name, parameters));
    }

    /**
     * Returns the name of the type without its package, like {@code Outer.Inner},
     * or empty if it is (nested in) a local or anonymous class.
     */
    private static Optional<String> typeName(CtType<?> type) {
        if (type == null || type instanceof CtTypeParameter || type.isAnonymous() || type.isLocalType()) {
            return Optional.empty();
        }

        if (type.isTopLevel()) {
            return Optional.of(type.getSimpleName());
        }

        return typeName(type.getDeclaringType()).map(outer -> outer + "." + type.getSimpleName());
    }

    private static Optional<List<String>> parameters(CtExecutable<?> executable) {
        List<String> result = new ArrayList<>();
        for (CtParameter<?> parameter : executable.getParameters()) {
            Optional<String> name = typeReferenceName(parameter.getType());
            if (name.isEmpty()) {
                return Optional.empty();
            }
            result.add(name.get());
        }
        return Optional.of(result);
    }

    /**
     * Returns the name of a parameter type as it is written in a selector: without package and
     * type arguments ({@code List}, {@code Map.Entry}), type variables as declared ({@code T}) and
     * arrays and varargs as {@code []}.
     */
    private static Optional<String> typeReferenceName(CtTypeReference<?> reference) {
        return switch (reference) {
            case null -> Optional.empty();
            case CtArrayTypeReference<?> array -> typeReferenceName(array.getComponentType()).map(name -> name + "[]");
            case CtTypeParameterReference typeParameter -> Optional.of(typeParameter.getSimpleName());
            case CtTypeReference<?> type when type.isAnonymous() || type.isLocalType() -> Optional.empty();
            case CtTypeReference<?> type when type.getDeclaringType() != null ->
                typeReferenceName(type.getDeclaringType()).map(outer -> outer + "." + type.getSimpleName());
            case CtTypeReference<?> type -> Optional.of(type.getSimpleName());
        };
    }
}
