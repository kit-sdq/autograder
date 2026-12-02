package de.firemage.autograder.core.check.api;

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

class TestUseStringConstructor extends AbstractCheckTest {
    @Test
    void testCharacterArrayConversions() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                class Test {
                    String buildString(StringBuilder output, char[] array) {
                        for (char element : array) {
                            output.append(element);
                        }
                        return output.toString();
                    }

                    String buildString(char[] array) {
                        String result = "";
                        for (char element : array) {
                            result += element;
                        }
                        return result;
                    }

                    StringBuilder buildOutput(char[] array) {
                        StringBuilder output = new StringBuilder();
                        for (char element : array) {
                            output.append(element);
                        }
                        return output;
                    }
                }
                """
        ), List.of(ProblemType.USE_STRING_CONSTRUCTOR));

        assertSuggestion(problems, "output.append(new String(array))");
        assertSuggestion(problems, "return new String(array)");
        assertSuggestion(problems, "output.append(new String(array))");
        problems.assertExhausted();
    }

    @Test
    void testOtherLoopsAreIgnored() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                class Test {
                    String buildString(StringBuilder output, char[] array, Character[] boxed) {
                        for (Character element : boxed) {
                            output.append(element);
                        }
                        for (char element : array) {
                            output.append((int) element);
                        }
                        for (char element : array) {
                            output.append(element);
                            output.append(',');
                        }
                        String result = "prefix";
                        for (char element : array) {
                            result += element;
                        }
                        return result;
                    }

                    void appendIfNonEmpty(StringBuilder output, char[] array) {
                        for (char element : array) {
                            output.append(element);
                        }
                    }
                }
                """
        ), List.of(ProblemType.USE_STRING_CONSTRUCTOR));
        problems.assertExhausted();
    }

    private void assertSuggestion(ProblemIterator problems, String suggestion) {
        var problem = problems.next();
        assertEquals(ProblemType.USE_STRING_CONSTRUCTOR, problem.getProblemType());
        assertEquals(
            this.linter.translateMessage(new LocalizedMessage("common-reimplementation", Map.of("suggestion", suggestion))),
            this.linter.translateMessage(problem.getExplanation())
        );
    }
}
