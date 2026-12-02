package de.firemage.autograder.core.check.comment;

import de.firemage.autograder.api.LinterException;
import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.AbstractCheckTest;
import de.firemage.autograder.core.file.StringSourceInfo;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestDocumentedExceptionNotThrown extends AbstractCheckTest {
    @Test
    void testReportsCheckedExceptionsThatDoNotEscape() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                import java.io.IOException;

                class InvalidArgumentException extends Exception {}

                class Test {
                    /** @throws InvalidArgumentException if the arguments are invalid */
                    public static void main(String[] args) {}

                    /** @throws IOException if reading fails */
                    private void caught() {
                        try {
                            throw new IOException();
                        } catch (IOException ignored) {
                        }
                    }

                    /** @exception java.io.FileNotFoundException if the file is missing */
                    void unrelated() throws InvalidArgumentException {
                        throw new InvalidArgumentException();
                    }

                    /** @throws Exception if a checked exception escapes */
                    void uncheckedOnly() throws IllegalArgumentException {}
                }
                """
        ), List.of(ProblemType.DOCUMENTED_EXCEPTION_NOT_THROWN));

        assertDocumentedException(problems, "InvalidArgumentException");
        assertDocumentedException(problems, "java.io.IOException");
        assertDocumentedException(problems, "java.io.FileNotFoundException");
        assertDocumentedException(problems, "java.lang.Exception");
        problems.assertExhausted();
    }

    @Test
    void testDeclaredUncheckedAndUnresolvedExceptions() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                import java.io.IOException;

                interface Test {
                    /** @throws IOException if reading fails */
                    void declared() throws IOException;

                    /** @throws java.io.FileNotFoundException if the file is missing */
                    void declaredSupertype() throws IOException;

                    /** @throws IOException if reading fails */
                    void declaredSubtype() throws java.io.FileNotFoundException;

                    /**
                     * @throws IllegalArgumentException if the argument is invalid
                     * @throws AssertionError if the invariant is broken
                     * @throws MissingException if something goes wrong
                     * @throws String malformed tag
                     * @see IOException
                     */
                    void otherTags();

                    void undocumented() throws IOException;
                }
                """
        ), List.of(ProblemType.DOCUMENTED_EXCEPTION_NOT_THROWN));

        problems.assertExhausted();
    }

    private void assertDocumentedException(ProblemIterator problems, String exception) {
        var problem = problems.next();
        assertEquals(ProblemType.DOCUMENTED_EXCEPTION_NOT_THROWN, problem.getProblemType());
        assertEquals(
            this.linter.translateMessage(new LocalizedMessage("javadoc-documented-exception-not-thrown", Map.of("exception", exception))),
            this.linter.translateMessage(problem.getExplanation())
        );
    }
}
