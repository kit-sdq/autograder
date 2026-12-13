package de.firemage.autograder.cmd;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.firemage.autograder.api.AbstractProblemType;
import de.firemage.autograder.api.CheckConfiguration;
import de.firemage.autograder.api.DeclarationSelector;
import de.firemage.autograder.api.LinterConfigurationException;
import de.firemage.autograder.core.ProblemType;

import java.io.IOException;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class GradingConfigJson {
    private static final ObjectMapper MAPPER = new ObjectMapper()
        .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private GradingConfigJson() {
    }

    static CheckConfiguration parse(String source) throws IOException, LinterConfigurationException {
        Collection<ProblemType> problemsToReport = new LinkedHashSet<>();
        Map<AbstractProblemType, List<DeclarationSelector>> excludedPatterns = new HashMap<>();

        for (MistakeType mistakeType : MAPPER.readValue(source, Config.class).mistakeTypes()) {
            problemsToReport.addAll(mistakeType.autograderProblemTypes());
            for (var entry : mistakeType.autograderExcludedPatterns().entrySet()) {
                excludedPatterns.put(entry.getKey(), CheckConfigurationYaml.parseSelectors(entry.getKey(), entry.getValue()));
            }
        }

        return new CheckConfiguration(List.copyOf(problemsToReport), excludedPatterns);
    }

    private record Config(List<MistakeType> mistakeTypes) {
        private Config {
            Objects.requireNonNull(mistakeTypes, "Expected a grading config with mistakeTypes");
        }
    }

    private record MistakeType(
        List<ProblemType> autograderProblemTypes,
        @JsonSetter(contentNulls = Nulls.FAIL) Map<ProblemType, List<String>> autograderExcludedPatterns
    ) {
        private MistakeType {
            autograderProblemTypes = Objects.requireNonNullElse(autograderProblemTypes, List.of());
            autograderExcludedPatterns = Objects.requireNonNullElse(autograderExcludedPatterns, Map.of());
        }
    }
}
