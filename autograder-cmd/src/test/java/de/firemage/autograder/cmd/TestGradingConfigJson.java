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

    // The untouched parts contain things a JSON serializer would change: escapes, number formats, compact arrays.
    private static final String BEFORE_UPDATE = """
        {
            "shortName": "example",
            "ratingGroups": [{"shortName": "style", "displayName": "Stil \\u00fcber – ä", "negativeLimit": -2.50}],
            "mistakeTypes": [
                {
                    "shortName": "unused",
                    "autograderProblemTypes": [
                        "UNUSED_CODE_ELEMENT",
                        "USE_DIFFERENT_VISIBILITY"
                    ],
                    "autograderExcludedPatterns": {
                        "UNUSED_CODE_ELEMENT": [
                            "User#keepUnused()"
                        ]
                    },
                    "appliesTo": "style"
                },
                {
                    "shortName": "constants",
                    "autograderProblemTypes": ["FIELD_SHOULD_BE_CONSTANT"]
                },
                {
                    "shortName": "manual",
                    "appliesTo": "style"
                }
            ]
        }
        """;

    private static final Map<String, List<String>> UPDATED_SELECTORS = Map.of(
        "UNUSED_CODE_ELEMENT", List.of("User#foo(int)"),
        "USE_DIFFERENT_VISIBILITY", List.of("User", "Post#text"),
        "FIELD_SHOULD_BE_CONSTANT", List.of("Post#MAX"),
        // not used by any mistake type
        "EMPTY_BLOCK", List.of("Unrelated")
    );

    private static final String AFTER_UPDATE = """
        {
            "shortName": "example",
            "ratingGroups": [{"shortName": "style", "displayName": "Stil \\u00fcber – ä", "negativeLimit": -2.50}],
            "mistakeTypes": [
                {
                    "shortName": "unused",
                    "autograderProblemTypes": [
                        "UNUSED_CODE_ELEMENT",
                        "USE_DIFFERENT_VISIBILITY"
                    ],
                    "autograderExcludedPatterns": {
                        "UNUSED_CODE_ELEMENT": [
                            "User#foo(int)"
                        ],
                        "USE_DIFFERENT_VISIBILITY": [
                            "User",
                            "Post#text"
                        ]
                    },
                    "appliesTo": "style"
                },
                {
                    "shortName": "constants",
                    "autograderProblemTypes": ["FIELD_SHOULD_BE_CONSTANT"],
                    "autograderExcludedPatterns": {
                        "FIELD_SHOULD_BE_CONSTANT": [
                            "Post#MAX"
                        ]
                    }
                },
                {
                    "shortName": "manual",
                    "appliesTo": "style"
                }
            ]
        }
        """;

    @Test
    void keepsConfigIdenticalIfExclusionsDoNotChange() throws IOException {
        assertEquals(BEFORE_UPDATE, GradingConfigJson.updateExclusions(
            BEFORE_UPDATE, Map.of("UNUSED_CODE_ELEMENT", List.of("User#keepUnused()"))
        ));
        assertEquals(CONFIG, GradingConfigJson.updateExclusions(
            CONFIG, Map.of("UNUSED_CODE_ELEMENT", List.of("User#keepUnused()", "Post"))
        ));
    }

    @Test
    void replacesAndInsertsExclusions() throws IOException, LinterConfigurationException {
        String updated = GradingConfigJson.updateExclusions(BEFORE_UPDATE, UPDATED_SELECTORS);

        assertEquals(AFTER_UPDATE, updated);
        assertEquals(Map.of(
            ProblemType.UNUSED_CODE_ELEMENT, List.of(DeclarationSelector.parse("User#foo(int)")),
            ProblemType.USE_DIFFERENT_VISIBILITY, List.of(DeclarationSelector.parse("User"), DeclarationSelector.parse("Post#text")),
            ProblemType.FIELD_SHOULD_BE_CONSTANT, List.of(DeclarationSelector.parse("Post#MAX"))
        ), GradingConfigJson.parse(updated).excludedPatterns());
    }

    @Test
    void keepsLineSeparatorAndIndentation() throws IOException {
        String before = BEFORE_UPDATE.replace("    ", "\t").replace("\n", "\r\n");
        String after = AFTER_UPDATE.replace("    ", "\t").replace("\n", "\r\n");

        assertEquals(after, GradingConfigJson.updateExclusions(before, UPDATED_SELECTORS));
    }

    @Test
    void emptiesExistingExclusions() throws IOException {
        assertEquals(
            BEFORE_UPDATE.replaceFirst("(?s)\"autograderExcludedPatterns\": \\{.*?\n            }", "\"autograderExcludedPatterns\": {}"),
            GradingConfigJson.updateExclusions(BEFORE_UPDATE, Map.of())
        );
    }

    @Test
    void updatesEveryMistakeTypeOfAProblemType() throws IOException, LinterConfigurationException {
        String updated = GradingConfigJson.updateExclusions(mistakeTypes("""
            {"shortName": "a", "autograderProblemTypes": ["UNUSED_CODE_ELEMENT"]},
            {"shortName": "b", "autograderProblemTypes": ["UNUSED_CODE_ELEMENT"]}
            """), Map.of("UNUSED_CODE_ELEMENT", List.of("User")));

        assertEquals(2, updated.split("autograderExcludedPatterns", -1).length - 1, updated);
        assertEquals(
            Map.of(ProblemType.UNUSED_CODE_ELEMENT, List.of(DeclarationSelector.parse("User"))),
            GradingConfigJson.parse(updated).excludedPatterns()
        );
    }

    private static final String CANONICAL = """
        {
            "shortName": "example",
            "allowedExercises": [1, 22],
            "ratingGroups": [
                {
                    "shortName": "style",
                    "displayName": "Stil über – ä",
                    "negativeLimit": -2.50,
                    "positiveLimit": 0,
                    "additionalDisplayNames": {}
                }
            ],
            "mistakeTypes": [
                {
                    "shortName": "unused",
                    "penaltyRule": {
                        "shortName": "thresholdPenalty",
                        "threshold": 1.0,
                        "penalty": 2
                    },
                    "autograderProblemTypes": [
                        "UNUSED_CODE_ELEMENT"
                    ],
                    "autograderExcludedPatterns": {
                        "UNUSED_CODE_ELEMENT": [
                            "User#keepUnused()"
                        ]
                    }
                },
                {
                    "shortName": "manual",
                    "autograderProblemTypes": []
                }
            ]
        }""";

    @Test
    void keepsCanonicalConfig() throws IOException {
        assertEquals(CANONICAL, GradingConfigJson.format(CANONICAL));
        assertEquals(CANONICAL.replace("\n", "\r\n"), GradingConfigJson.format(CANONICAL.replace("\n", "\r\n")));
    }

    @Test
    void formatsConfig() throws IOException {
        String expected = """
            {
                "shortName": "example",
                "ratingGroups": [
                    {
                        "shortName": "style",
                        "displayName": "Stil über – ä",
                        "negativeLimit": -2.50
                    }
                ],
                "mistakeTypes": [
                    {
                        "shortName": "unused",
                        "autograderProblemTypes": [
                            "UNUSED_CODE_ELEMENT",
                            "USE_DIFFERENT_VISIBILITY"
                        ],
                        "autograderExcludedPatterns": {
                            "UNUSED_CODE_ELEMENT": [
                                "User#keepUnused()"
                            ]
                        },
                        "appliesTo": "style"
                    },
                    {
                        "shortName": "constants",
                        "autograderProblemTypes": [
                            "FIELD_SHOULD_BE_CONSTANT"
                        ]
                    },
                    {
                        "shortName": "manual",
                        "appliesTo": "style"
                    }
                ]
            }""";

        assertEquals(expected, GradingConfigJson.format(BEFORE_UPDATE));
        assertEquals(
            expected.replace("\n", "\r\n"),
            GradingConfigJson.format(BEFORE_UPDATE.replace("    ", "\t").replace("\n", "\r\n"))
        );
    }

    @Test
    void updatingKeepsConfigCanonical() throws IOException {
        String updated = GradingConfigJson.updateExclusions(CANONICAL, UPDATED_SELECTORS);

        assertEquals(GradingConfigJson.format(updated), updated);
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
