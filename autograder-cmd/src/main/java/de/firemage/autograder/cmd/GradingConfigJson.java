package de.firemage.autograder.cmd;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.core.util.Separators;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.util.RawValue;
import de.firemage.autograder.api.AbstractProblemType;
import de.firemage.autograder.api.CheckConfiguration;
import de.firemage.autograder.api.DeclarationSelector;
import de.firemage.autograder.api.LinterConfigurationException;
import de.firemage.autograder.core.ProblemType;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class GradingConfigJson {
    private static final ObjectMapper MAPPER = new ObjectMapper()
        .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        // keeps numbers like 2.50 or 1.0 exactly as they are written
        .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
        .configure(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES, false);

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

    /**
     * Replaces the excluded patterns of every mistake type with the given selectors.
     * The rest of the config stays exactly as it is.
     *
     * @param source the grading config
     * @param selectors the selectors to exclude for each problem type
     * @return the updated grading config
     * @throws IOException if the config is not valid JSON
     */
    static String updateExclusions(String source, Map<String, ? extends Collection<String>> selectors) throws IOException {
        Format format = Format.of(source);
        StringBuilder result = new StringBuilder(source);

        // edit from back to front, so the offsets of the earlier mistake types stay valid
        for (MistakeTypeLocation location : locateMistakeTypes(source).reversed()) {
            if (location.problemTypesKey() < 0) {
                continue;
            }

            Map<String, Collection<String>> exclusions = new LinkedHashMap<>();
            for (String problemType : location.problemTypes()) {
                Collection<String> excluded = selectors.get(problemType);
                if (excluded != null && !excluded.isEmpty()) {
                    exclusions.put(problemType, excluded);
                }
            }

            String indent = indentOfLine(source, location.problemTypesKey());
            String value = MAPPER.writer(format.printer()).writeValueAsString(exclusions)
                .replace(format.lineSeparator(), format.lineSeparator() + indent);
            if (location.exclusionsStart() >= 0) {
                result.replace(location.exclusionsStart(), location.exclusionsEnd(), value);
            } else if (!exclusions.isEmpty()) {
                result.insert(location.problemTypesEnd(),
                    "," + format.lineSeparator() + indent + "\"autograderExcludedPatterns\": " + value);
            }
        }

        return result.toString();
    }

    /**
     * Formats the grading config the way they are written by hand, keeping its line separator.
     *
     * @param source the grading config
     * @return the formatted grading config
     * @throws IOException if the config is not valid JSON
     */
    static String format(String source) throws IOException {
        JsonNode tree = MAPPER.readTree(source);
        writeNumberArraysInline(tree);

        var format = new Format(Format.of(source).lineSeparator(), "    ");
        return MAPPER.writer(format.printer()).writeValueAsString(tree);
    }

    /**
     * Arrays of numbers like {@code "allowedExercises": [1, 2]} are written on one line,
     * the pretty printer would put every number on its own line.
     */
    private static void writeNumberArraysInline(JsonNode node) {
        if (!(node instanceof ObjectNode object)) {
            node.forEach(GradingConfigJson::writeNumberArraysInline);
            return;
        }

        for (var property : object.properties()) {
            JsonNode value = property.getValue();
            if (value.isArray() && !value.isEmpty() && value.valueStream().allMatch(JsonNode::isNumber)) {
                object.putRawValue(property.getKey(), new RawValue(value.toString().replace(",", ", ")));
            } else {
                writeNumberArraysInline(value);
            }
        }
    }

    private static List<MistakeTypeLocation> locateMistakeTypes(String source) throws IOException {
        List<MistakeTypeLocation> result = new ArrayList<>();
        try (JsonParser parser = MAPPER.createParser(source)) {
            parser.nextToken();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                String name = parser.currentName();
                parser.nextToken();
                if (!name.equals("mistakeTypes")) {
                    parser.skipChildren();
                    continue;
                }

                while (parser.nextToken() == JsonToken.START_OBJECT) {
                    result.add(locateMistakeType(parser));
                }
            }
        }
        return result;
    }

    private static MistakeTypeLocation locateMistakeType(JsonParser parser) throws IOException {
        List<String> problemTypes = List.of();
        int problemTypesKey = -1;
        int problemTypesEnd = -1;
        int exclusionsStart = -1;
        int exclusionsEnd = -1;

        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String name = parser.currentName();
            int key = (int) parser.currentTokenLocation().getCharOffset();
            parser.nextToken();
            int start = (int) parser.currentTokenLocation().getCharOffset();

            if (name.equals("autograderProblemTypes")) {
                problemTypes = Arrays.asList(Objects.requireNonNullElse(MAPPER.readValue(parser, String[].class), new String[0]));
                problemTypesKey = key;
                problemTypesEnd = (int) parser.currentLocation().getCharOffset();
            } else if (name.equals("autograderExcludedPatterns")) {
                parser.skipChildren();
                exclusionsStart = start;
                exclusionsEnd = (int) parser.currentLocation().getCharOffset();
            } else {
                parser.skipChildren();
            }
        }

        return new MistakeTypeLocation(problemTypes, problemTypesKey, problemTypesEnd, exclusionsStart, exclusionsEnd);
    }

    private static String indentOfLine(String source, int offset) {
        int lineStart = source.lastIndexOf('\n', offset - 1) + 1;
        String line = source.substring(lineStart, offset);
        return line.substring(0, line.length() - line.stripLeading().length());
    }

    /**
     * Where the relevant parts of a mistake type are in the config, -1 if they are missing.
     */
    private record MistakeTypeLocation(
        List<String> problemTypes, int problemTypesKey, int problemTypesEnd, int exclusionsStart, int exclusionsEnd
    ) {
    }

    private record Format(String lineSeparator, String indentStep) {
        private static Format of(String source) {
            String lineSeparator = source.contains("\r\n") ? "\r\n" : "\n";
            String indentStep = source.lines()
                .map(line -> line.substring(0, line.length() - line.stripLeading().length()))
                .filter(indent -> !indent.isEmpty())
                .findFirst()
                .orElse("    ");
            return new Format(lineSeparator, indentStep);
        }

        private DefaultPrettyPrinter printer() {
            var indenter = new DefaultIndenter(this.indentStep, this.lineSeparator);
            return new DefaultPrettyPrinter(Separators.createDefaultInstance()
                    .withObjectFieldValueSpacing(Separators.Spacing.AFTER)
                    .withObjectEmptySeparator("")
                    .withArrayEmptySeparator(""))
                .withObjectIndenter(indenter)
                .withArrayIndenter(indenter);
        }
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
