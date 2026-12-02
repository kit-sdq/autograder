package de.firemage.autograder.core.check.complexity;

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

class TestSimplifyBooleanComparison extends AbstractCheckTest {
    private static final List<ProblemType> PROBLEM_TYPES = List.of(ProblemType.SIMPLIFY_BOOLEAN_COMPARISON);

    @ParameterizedTest
    @CsvSource(
        delimiter = ';',
        useHeadersInDisplayName = true,
        value = {
            " Expression                                                    ; Arguments                     ; Expected                     ",
            " isInitialized && !isResolved || !isInitialized && isResolved   ; ''                            ; isInitialized != isResolved ",
            " ready && active || !active && !ready                           ; boolean ready, boolean active ; ready == active              ",
            " ready && !active || !ready && active                           ; Boolean ready, Boolean active ;                              ",
            " cancelled && !ready || !cancelled && ready                     ; boolean ready                 ;                              ",
            " ready && !next() || !ready && next()                           ; boolean ready                 ;                              ",
        }
    )
    void testExpressions(String expression, String arguments, String expected) throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                public class Test {
                    private boolean isInitialized;
                    private boolean isResolved;
                    private volatile boolean cancelled;

                    boolean test(%s) {
                        return %s;
                    }

                    boolean next() {
                        return System.nanoTime() > 0;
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
