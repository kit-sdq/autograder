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

class TestSimplifyStringSubstring extends AbstractCheckTest {
    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = {
            " Expression                                                    | Expected                          ",
            " local.substring(start, local.length())                       | local.substring(start)            ",
            " text.substring(0, text.length())                             | text.substring(0)                 ",
            " \"example\".substring(start, \"example\".length())              | \"example\".substring(start)        ",
            " \"example\".substring(start, 7)                               | \"example\".substring(start)        ",
            " \"example\".substring(start, 6)                               |                                   ",
            " other.fixed.substring(start, other.fixed.length())            | other.fixed.substring(start)      ",
            " this.fixed.substring(start, this.fixed.length())              | this.fixed.substring(start)       ",
            " text.substring(start)                                        |                                   ",
            " text.substring(start, local.length())                        |                                   ",
            " text.substring(start, text.length() - 1)                     |                                   ",
            " text.substring(start, 7)                                     |                                   ",
            " text.substring(start, (byte) text.length())                  |                                   ",
            " text.substring((text = local).length(), text.length())        |                                   ",
            " getText().substring(start, getText().length())                |                                   ",
            " mutable.substring(start, mutable.length())                   |                                   ",
            " other.substring(start, other.length())                        |                                   ",
        }
    )
    void testExpressions(String expression, String expected) throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                public class Test {
                    private final String fixed = "fixed";
                    private String mutable = "mutable";

                    private String getText() {
                        return mutable;
                    }

                    private String substring(int start, int end) {
                        return fixed.substring(start, end);
                    }

                    private int length() {
                        return fixed.length();
                    }

                    public String test(Test other, String text, int start) {
                        String local = "local";
                        return %s;
                    }
                }
                """.formatted(expression)
        ), List.of(ProblemType.SIMPLIFY_STRING_SUBSTRING));

        if (expected != null) {
            assertEquals(
                this.linter.translateMessage(new LocalizedMessage("common-reimplementation", Map.of("suggestion", expected))),
                this.linter.translateMessage(problems.next().getExplanation())
            );
        }
        problems.assertExhausted();
    }
}
