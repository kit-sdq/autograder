package de.firemage.autograder.api;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public record CheckConfiguration(
    List<? extends AbstractProblemType> problemsToReport,
    Map<AbstractProblemType, List<DeclarationSelector>> excludedPatterns
) {
    public CheckConfiguration {
        excludedPatterns = excludedPatterns == null ? Map.of() : excludedPatterns.entrySet().stream()
            .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> List.copyOf(entry.getValue())));
    }

    public static CheckConfiguration empty() {
        return new CheckConfiguration(List.of(), Map.of());
    }

    public static CheckConfiguration fromProblemTypes(List<? extends AbstractProblemType> problemsToReport) {
        return new CheckConfiguration(problemsToReport, Map.of());
    }

    public static CheckConfiguration fromProblemTypes(
        List<? extends AbstractProblemType> problemsToReport,
        Map<? extends AbstractProblemType, ? extends List<DeclarationSelector>> excludedPatterns
    ) {
        return new CheckConfiguration(problemsToReport, Map.copyOf(excludedPatterns));
    }
}
