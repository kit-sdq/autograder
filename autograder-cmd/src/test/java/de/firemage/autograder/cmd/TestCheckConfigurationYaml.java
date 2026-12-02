package de.firemage.autograder.cmd;

import de.firemage.autograder.api.DeclarationSelector;
import de.firemage.autograder.api.LinterConfigurationException;
import de.firemage.autograder.core.ProblemType;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestCheckConfigurationYaml {
    @Test
    void parsesExclusionsAndLegacyList() throws Exception {
        var config = CheckConfigurationYaml.parse("""
            problemsToReport: [FIELD_SHOULD_BE_CONSTANT, UNUSED_CODE_ELEMENT]
            excludedPatterns:
              FIELD_SHOULD_BE_CONSTANT: [Post#value]
              UNUSED_CODE_ELEMENT: [User]
            """);
        assertEquals(List.of(ProblemType.FIELD_SHOULD_BE_CONSTANT, ProblemType.UNUSED_CODE_ELEMENT), config.problemsToReport());
        assertEquals(Map.of(
            ProblemType.FIELD_SHOULD_BE_CONSTANT, List.of(DeclarationSelector.parse("Post#value")),
            ProblemType.UNUSED_CODE_ELEMENT, List.of(DeclarationSelector.parse("User"))
        ), config.excludedPatterns());
        assertEquals(List.of(ProblemType.UNUSED_CODE_ELEMENT),
            CheckConfigurationYaml.parse("[UNUSED_CODE_ELEMENT]").problemsToReport());
    }

    @Test
    void rejectsUnknownTypeAndMalformedSelector() {
        assertThrows(IOException.class, () -> CheckConfigurationYaml.parse("""
            excludedPatterns:
              UNKNOWN_CHECK: [User]
            """));
        assertThrows(LinterConfigurationException.class, () -> CheckConfigurationYaml.parse("""
            excludedPatterns:
              UNUSED_CODE_ELEMENT: ["User#setAccountType(AccountType,)"]
            """));
    }
}
