package de.firemage.autograder.core.check.api;

import de.firemage.autograder.api.LinterException;
import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.AbstractCheckTest;
import de.firemage.autograder.core.file.StringSourceInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestRedundantStringConversion extends AbstractCheckTest {
    private static final List<ProblemType> PROBLEM_TYPES = List.of(ProblemType.REDUNDANT_STRING_CONVERSION);

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = {
            " Expression                                     | Arguments             | Expected                            ",
            " Integer.toString(health) + \"/8000 LP\"         | int health            | health + \"/8000 LP\"                ",
            " \"total \" + String.valueOf(health + bonus)     | int health, int bonus | \"total \" + (health + bonus)        ",
            " Integer.toString(health) + String.valueOf(bonus) | int health, int bonus | health + String.valueOf(bonus)    ",
            " Integer.toString((int) letter) + \" points\"    | char letter           | (int) letter + \" points\"           ",
            " Integer.toString(health, 16) + \" hex\"         | int health            |                                     ",
            " Integer.toString(letter) + \" number\"          | char letter           |                                     ",
            " Integer.toString(boxed) + \" points\"           | Integer boxed         |                                     ",
            " String.valueOf(characters) + \"!\"              | char[] characters     |                                     ",
            " Integer.toString(health)                       | int health            |                                     ",
        }
    )
    void testExpressions(String expression, String arguments, String expected) throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                public class Test {
                    public static String test(%s) {
                        return %s;
                    }
                }
                """.formatted(arguments, expression)
        ), PROBLEM_TYPES);

        if (expected != null) {
            assertEquals(
                this.linter.translateMessage(new LocalizedMessage("common-reimplementation", Map.of("suggestion", expected))),
                this.linter.translateMessage(problems.next().getExplanation())
            );
        }
        problems.assertExhausted();
    }
}
