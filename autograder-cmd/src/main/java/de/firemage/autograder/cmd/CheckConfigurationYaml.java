package de.firemage.autograder.cmd;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import de.firemage.autograder.api.AbstractProblemType;
import de.firemage.autograder.api.CheckConfiguration;
import de.firemage.autograder.api.DeclarationSelector;
import de.firemage.autograder.api.LinterConfigurationException;
import de.firemage.autograder.core.ProblemType;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class CheckConfigurationYaml {
    private static final ObjectMapper MAPPER = new ObjectMapper(new YAMLFactory())
        .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS);

    private CheckConfigurationYaml() {}

    static CheckConfiguration parse(String source) throws IOException, LinterConfigurationException {
        if (source.stripLeading().startsWith("[")) {
            source = "problemsToReport: " + source.stripLeading();
        }

        var yaml = MAPPER.readValue(source, Config.class);
        if (yaml == null) {
            return CheckConfiguration.empty();
        }
        Map<AbstractProblemType, List<DeclarationSelector>> exclusions = new HashMap<>();
        if (yaml.excludedPatterns() != null) {
            for (var entry : yaml.excludedPatterns().entrySet()) {
                if (entry.getValue() == null) {
                    throw new LinterConfigurationException("Expected a list of declaration selectors for " + entry.getKey());
                }
                exclusions.put(entry.getKey(), parseSelectors(entry.getKey(), entry.getValue()));
            }
        }
        var problems = yaml.problemsToReport() == null ? List.<ProblemType>of() : yaml.problemsToReport();
        return new CheckConfiguration(problems, exclusions);
    }

    private static List<DeclarationSelector> parseSelectors(ProblemType type, List<String> selectors)
        throws LinterConfigurationException {
        try {
            return selectors.stream().map(DeclarationSelector::parse).toList();
        } catch (IllegalArgumentException exception) {
            throw new LinterConfigurationException("Invalid excludedPatterns for %s: %s".formatted(type, exception.getMessage()), exception);
        }
    }

    private record Config(
        List<ProblemType> problemsToReport,
        Map<ProblemType, List<String>> excludedPatterns
    ) {}
}
