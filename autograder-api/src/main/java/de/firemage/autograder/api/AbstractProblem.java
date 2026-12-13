package de.firemage.autograder.api;

import java.util.Optional;

public interface AbstractProblem {
    String getCheckName();
    Translatable getLinterName();
    Translatable getExplanation();
    String getDisplayLocation();
    AbstractCodePosition getPosition();
    String getType();
    default Optional<Integer> getMaximumProblemsForCheck() {
        return Optional.empty();
    }

    /**
     * Returns the most precise selector that excludes this problem, when used for its problem type.
     *
     * @return the selector, or empty if this problem can not be excluded
     */
    default Optional<DeclarationSelector> getDeclarationSelector() {
        return Optional.empty();
    }
}
