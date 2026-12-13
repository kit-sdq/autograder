package de.firemage.autograder.cmd;

import de.firemage.autograder.api.DeclarationSelector;
import de.firemage.autograder.api.LinterConfigurationException;
import de.firemage.autograder.core.ProblemType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestGradingConfigJson {
    // Only resembles the structure of an artemis4j grading config, the content is made up.
    private static final String CONFIG = """
        {
            "shortName": "example",
            "allowedExercises": [1],
            "ratingGroups": [
                {
                    "shortName": "style",
                    "displayName": "Style",
                    "negativeLimit": -2.5,
                    "positiveLimit": 0
                }
            ],
            "mistakeTypes": [
                {
                    "shortName": "custom",
                    "message": "",
                    "button": "Custom",
                    "penaltyRule": {
                        "shortName": "customPenalty"
                    },
                    "appliesTo": "style",
                    "autograderProblemTypes": [
                        "UNUSED_CODE_ELEMENT",
                        "USE_DIFFERENT_VISIBILITY"
                    ],
                    "autograderExcludedPatterns": {
                        "UNUSED_CODE_ELEMENT": [
                            "User#keepUnused()",
                            "Post"
                        ]
                    }
                },
                {
                    "shortName": "constants",
                    "message": "Use constants",
                    "button": "Constants",
                    "penaltyRule": {
                        "shortName": "thresholdPenalty",
                        "threshold": 2,
                        "penalty": 0.5
                    },
                    "appliesTo": "style",
                    "enabledForExercises": "does-not-match-anything",
                    "autograderProblemTypes": [
                        "FIELD_SHOULD_BE_CONSTANT"
                    ]
                },
                {
                    "shortName": "manual",
                    "message": "Only graded manually",
                    "button": "Manual",
                    "penaltyRule": {
                        "shortName": "stackingPenalty",
                        "penalty": 1
                    },
                    "appliesTo": "style"
                }
            ]
        }
        """;

    @Test
    void readsProblemTypesAndExclusions() throws IOException, LinterConfigurationException {
        var config = GradingConfigJson.parse(CONFIG);

        // `enabledForExercises` is not evaluated, the config is assumed to belong to the exercise
        assertEquals(
            List.of(ProblemType.UNUSED_CODE_ELEMENT, ProblemType.USE_DIFFERENT_VISIBILITY, ProblemType.FIELD_SHOULD_BE_CONSTANT),
            config.problemsToReport()
        );
        assertEquals(Map.of(
            ProblemType.UNUSED_CODE_ELEMENT,
            List.of(DeclarationSelector.parse("User#keepUnused()"), DeclarationSelector.parse("Post"))
        ), config.excludedPatterns());
    }

    @Test
    void usesProblemTypeOnce() throws IOException, LinterConfigurationException {
        var config = GradingConfigJson.parse(mistakeTypes("""
            {"shortName": "a", "autograderProblemTypes": ["UNUSED_CODE_ELEMENT", "UNUSED_CODE_ELEMENT"]}
            """));

        assertEquals(List.of(ProblemType.UNUSED_CODE_ELEMENT), config.problemsToReport());
    }

    @Test
    void rejectsUnknownProblemType() {
        assertThrows(IOException.class, () -> GradingConfigJson.parse(mistakeTypes("""
            {"shortName": "a", "autograderProblemTypes": ["NOT_A_PROBLEM_TYPE"]}
            """)));
        assertThrows(IOException.class, () -> GradingConfigJson.parse(mistakeTypes("""
            {"shortName": "a", "autograderProblemTypes": ["UNUSED_CODE_ELEMENT"],
             "autograderExcludedPatterns": {"NOT_A_PROBLEM_TYPE": ["User"]}}
            """)));
    }

    @Test
    void usesProblemTypeOfMultipleMistakeTypesOnce() throws IOException, LinterConfigurationException {
        var config = GradingConfigJson.parse(mistakeTypes("""
            {"shortName": "a", "autograderProblemTypes": ["UNUSED_CODE_ELEMENT"]},
            {"shortName": "b", "autograderProblemTypes": ["UNUSED_CODE_ELEMENT", "FIELD_SHOULD_BE_CONSTANT"]}
            """));

        assertEquals(List.of(ProblemType.UNUSED_CODE_ELEMENT, ProblemType.FIELD_SHOULD_BE_CONSTANT), config.problemsToReport());
    }

    @ParameterizedTest
    @ValueSource(strings = {"[\"User#\"]", "[\"User#foo(String,)\"]"})
    void rejectsMalformedSelectors(String selectors) {
        assertThrows(LinterConfigurationException.class, () -> GradingConfigJson.parse(exclusions(selectors)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[null]"})
    void rejectsMissingSelectors(String selectors) {
        assertThrows(IOException.class, () -> GradingConfigJson.parse(exclusions(selectors)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"mistakeTypes\": null}", "{\"problemsToReport\": [\"UNUSED_CODE_ELEMENT\"]}"})
    void rejectsConfigWithoutMistakeTypes(String config) {
        assertThrows(IOException.class, () -> GradingConfigJson.parse(config));
    }

    private static String exclusions(String selectors) {
        return mistakeTypes("""
            {"shortName": "a", "autograderProblemTypes": ["UNUSED_CODE_ELEMENT"],
             "autograderExcludedPatterns": {"UNUSED_CODE_ELEMENT": %s}}
            """.formatted(selectors));
    }

    private static String mistakeTypes(String mistakeTypes) {
        return "{\"mistakeTypes\": [%s]}".formatted(mistakeTypes);
    }
}
