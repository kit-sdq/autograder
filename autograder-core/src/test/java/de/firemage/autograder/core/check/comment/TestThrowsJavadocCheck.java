package de.firemage.autograder.core.check.comment;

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

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestThrowsJavadocCheck extends AbstractCheckTest {
    @Test
    void testConstructorThrowsTags() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                public class Test {
                    /** @throws IllegalArgumentException if the argument is null */
                    public Test() {
                        throw new IllegalArgumentException("Error");
                    }

                    /** @throws IllegalStateException */
                    public Test(String value) {
                        throw new IllegalArgumentException("Error");
                    }

                    /** @throws IllegalStateException */
                    private Test(int value) {
                        throw new IllegalArgumentException("Error");
                    }
                }
                """
        ), List.of(ProblemType.JAVADOC_UNDOCUMENTED_THROWS));

        Problem problem = problems.next();
        assertUndocumentedThrows(problem, "IllegalArgumentException");
        assertEquals(9, problem.getPosition().startLine());
        problems.assertExhausted();
    }

    @Test
    void testMethodThrowsTags() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                public class Test {
                    /** @throws RuntimeException */
                    public static void main(String[] args) {
                        throw new RuntimeException();
                    }

                    /**
                     * @throws IllegalStateException something went wrong
                     * @throws NullPointerException if the argument is null
                     */
                    public static void a() {
                        throw new IllegalArgumentException("Error");
                    }

                    /**
                     * @throws IllegalStateException something went wrong
                     * @throws NullPointerException if the argument is null
                     */
                    private static void b() {
                        throw new IllegalArgumentException("Error");
                    }

                    /**
                     * @exception IllegalStateException something went wrong
                     * @exception IllegalArgumentException if the argument is null
                     */
                    public static void c() {
                        throw new IllegalArgumentException("Error");
                    }

                    /** Does some things. */
                    public static void doesSomething(String foo) {
                        switch (foo) {
                            case "a":
                                System.out.println("a");
                                break;
                            default:
                                throw new IllegalArgumentException("Error");
                        }
                    }
                }
                """
        ), List.of(ProblemType.JAVADOC_UNDOCUMENTED_THROWS));

        Problem problem = problems.next();
        assertUndocumentedThrows(problem, "IllegalArgumentException");
        assertEquals(12, problem.getPosition().startLine());
        problems.assertExhausted();
    }

    @Test
    void testCaughtExceptionsWithBothChecksEnabled() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                import java.io.FileNotFoundException;
                import java.io.IOException;

                class Test {
                    /** Handles its own exceptions. */
                    public void caughtByOuterHandler() {
                        try {
                            try {
                                throw new FileNotFoundException();
                            } catch (IllegalStateException ignored) {
                            }
                        } catch (IOException | IllegalArgumentException ignored) {
                        }
                    }

                    /** @throws IOException if reading fails */
                    public void documentedButCaught() {
                        try {
                            throw new IOException();
                        } catch (IOException ignored) {
                        }
                    }

                    /** Creates a runnable. */
                    public Runnable deferred() {
                        return () -> { throw new IllegalStateException(); };
                    }
                }
                """
        ), List.of(ProblemType.JAVADOC_UNDOCUMENTED_THROWS, ProblemType.DOCUMENTED_EXCEPTION_NOT_THROWN));

        assertEquals(ProblemType.DOCUMENTED_EXCEPTION_NOT_THROWN, problems.next().getProblemType());
        problems.assertExhausted();
    }

    @Test
    void testExceptionsFromHandlersAndFinallyStillNeedDocumentation() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                class Test {
                    /** Handles a state error. */
                    public void handle() {
                        try {
                            throw new IllegalStateException();
                        } catch (IllegalStateException error) {
                            throw new IllegalArgumentException();
                        } catch (IllegalArgumentException ignored) {
                        }
                    }

                    /** Handles a state error with cleanup. */
                    public void cleanup() {
                        try {
                            throw new IllegalStateException();
                        } catch (IllegalStateException ignored) {
                        } finally {
                            throw new IllegalStateException();
                        }
                    }
                }
                """
        ), List.of(ProblemType.JAVADOC_UNDOCUMENTED_THROWS));

        assertUndocumentedThrows(problems.next(), "IllegalArgumentException");
        assertUndocumentedThrows(problems.next(), "IllegalStateException");
        problems.assertExhausted();
    }

    private void assertUndocumentedThrows(Problem problem, String exception) {
        assertEquals(ProblemType.JAVADOC_UNDOCUMENTED_THROWS, problem.getProblemType());
        assertEquals(
            this.linter.translateMessage(new LocalizedMessage("javadoc-undocumented-throws", Map.of("exp", exception))),
            this.linter.translateMessage(problem.getExplanation())
        );
    }
}
