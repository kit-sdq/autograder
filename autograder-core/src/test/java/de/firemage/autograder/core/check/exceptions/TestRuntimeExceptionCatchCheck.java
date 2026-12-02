package de.firemage.autograder.core.check.exceptions;

import de.firemage.autograder.api.LinterException;
import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.Problem;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.AbstractCheckTest;
import de.firemage.autograder.core.file.StringSourceInfo;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestRuntimeExceptionCatchCheck extends AbstractCheckTest {
    @Test
    void testDisjointCatchDiagnostics() throws IOException, LinterException {
        var source = StringSourceInfo.fromSourceString("Test", """
            public class Test {
                void test(Runnable task) {
                    try {
                        task.run();
                    } catch (NullPointerException exception) {
                        System.out.println(exception);
                    }
                    try {
                        task.run();
                    } catch (IllegalStateException exception) {
                        System.out.println(exception);
                    }
                }
            }
            """);

        var both = this.check(source, List.of(
            ProblemType.RUNTIME_EXCEPTION_CAUGHT, ProblemType.EXCEPTION_SHOULD_NEVER_BE_CAUGHT
        ));
        assertEquals(Map.of(5, ProblemType.EXCEPTION_SHOULD_NEVER_BE_CAUGHT, 10, ProblemType.RUNTIME_EXCEPTION_CAUGHT),
            both.stream().collect(Collectors.toMap(problem -> problem.getPosition().startLine(), Problem::getProblemType)));

        var runtimeOnly = this.checkIterator(source, List.of(ProblemType.RUNTIME_EXCEPTION_CAUGHT));
        assertEquals(10, runtimeOnly.next().getPosition().startLine());
        runtimeOnly.assertExhausted();

        var specificOnly = this.checkIterator(source, List.of(ProblemType.EXCEPTION_SHOULD_NEVER_BE_CAUGHT));
        assertEquals(5, specificOnly.next().getPosition().startLine());
        specificOnly.assertExhausted();
    }

    @Test
    void testMultiCatchReportsEachExceptionTypeSeparately() throws IOException, LinterException {
        var source = StringSourceInfo.fromSourceString("Test", """
            public class Test {
                void test(Runnable task) {
                    try {
                        task.run();
                    } catch (NullPointerException | IllegalStateException | NumberFormatException exception) {
                        System.out.println(exception);
                    }
                }
            }
            """);

        var problems = this.check(source, List.of(
            ProblemType.RUNTIME_EXCEPTION_CAUGHT, ProblemType.EXCEPTION_SHOULD_NEVER_BE_CAUGHT
        )).stream().collect(Collectors.toMap(Problem::getProblemType, problem -> problem));
        assertEquals(2, problems.size());

        var specific = problems.get(ProblemType.EXCEPTION_SHOULD_NEVER_BE_CAUGHT);
        var generic = problems.get(ProblemType.RUNTIME_EXCEPTION_CAUGHT);
        assertEquals(this.linter.translateMessage(new LocalizedMessage(
            "exception-controlflow-should-not-be-caught", Map.of("exception", "NullPointerException")
        )), this.linter.translateMessage(specific.getExplanation()));
        assertEquals(this.linter.translateMessage(new LocalizedMessage(
            "runtime-exception-caught", Map.of("exception", "IllegalStateException")
        )), this.linter.translateMessage(generic.getExplanation()));
        assertEquals(specific.getPosition().startLine(), generic.getPosition().startLine());
        assertTrue(specific.getPosition().endColumn() < generic.getPosition().startColumn());
    }
}
