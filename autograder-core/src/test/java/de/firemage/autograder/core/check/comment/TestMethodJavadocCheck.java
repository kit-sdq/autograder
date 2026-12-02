package de.firemage.autograder.core.check.comment;

import de.firemage.autograder.api.LinterException;
import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.Problem;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.AbstractCheckTest;import de.firemage.autograder.core.file.SourceInfo;
import de.firemage.autograder.core.file.StringSourceInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestMethodJavadocCheck extends AbstractCheckTest {
    private static final List<ProblemType> PROBLEM_TYPES = List.of(
        ProblemType.JAVADOC_MISSING_PARAMETER_TAG,
        ProblemType.JAVADOC_UNKNOWN_PARAMETER_TAG,
        ProblemType.JAVADOC_UNEXPECTED_TAG
    );

    void assertEqualsMissing(Problem problem, String param) {
        assertEquals(
            this.linter.translateMessage(new LocalizedMessage(
                "javadoc-method-exp-param-missing",
                Map.of("param", param)
            )),
            this.linter.translateMessage(problem.getExplanation())
        );
    }

    void assertEqualsUnknownParam(Problem problem, String param) {
        assertEquals(
            this.linter.translateMessage(new LocalizedMessage(
                "javadoc-method-exp-param-unknown",
                Map.of("param", param)
            )),
            this.linter.translateMessage(problem.getExplanation())
        );
    }

    void assertEqualsUnknownTag(Problem problem, String tag) {
        assertEquals(
            this.linter.translateMessage(new LocalizedMessage(
                "javadoc-unexpected-tag",
                Map.of("tag", tag)
            )),
            this.linter.translateMessage(problem.getExplanation())
        );
    }

    private static String makeJavadoc(String... entries) {
        return "/**%s%n */".formatted(
            Arrays.stream(entries).map("\n * "::concat).collect(Collectors.joining())
        );
    }

    private static SourceInfo makeTestClass(String returnType, String parameter, String... javadocEntries) {
        return StringSourceInfo.fromSourceString(
            "Test",
            """
                public class Test {
                    %s
                    public %s method(%s) {}
                }
                """.formatted(makeJavadoc(javadocEntries), returnType, parameter)
        );
    }

    @Test
    void inheritsParameterDocumentationThroughOverrides() throws IOException, LinterException {
        this.checkIterator(StringSourceInfo.fromSourceString("Test", """
            interface Revealer<T> {
                /**
                 * Reveals the piece.
                 *
                 * @param result receives the reveal event
                 */
                void reveal(T result);
            }

            abstract class Piece implements Revealer<ActionResult> {
                @Override
                public abstract void reveal(ActionResult action);
            }

            public class Test extends Piece {
                /** Does nothing because this piece is always revealed. */
                @Override
                public void reveal(ActionResult eventManager) {}
            }

            class ActionResult {}
            """), PROBLEM_TYPES).assertExhausted();
    }

    @Test
    void reportsMissingDocumentationWhenAnOverrideCannotInheritIt() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString("Test", """
            class Piece {
                void reveal(int result) {}
            }

            public class Test extends Piece {
                /**
                 * Does nothing because this piece is always revealed.
                 *
                 * @param result the old parameter name
                 */
                @Override
                void reveal(int eventManager) {}
            }
            """), PROBLEM_TYPES);

        assertEqualsMissing(problems.next(), "eventManager");
        assertEqualsUnknownParam(problems.next(), "result");
        problems.assertExhausted();
    }

    @Test
    void doesNotInheritFromPackagePrivateMethodInAnotherPackage() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceStrings(Map.of(
            "pieces.Piece", """
                package pieces;

                public class Piece {
                    /**
                     * Reveals the piece.
                     *
                     * @param result receives the reveal event
                     */
                    void reveal(int result) {}
                }
                """,
            "Test", """
                public class Test extends pieces.Piece {
                    /** Reveals another piece. */
                    public void reveal(int eventManager) {}
                }
                """
        )), PROBLEM_TYPES);

        assertEqualsMissing(problems.next(), "eventManager");
        problems.assertExhausted();
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = {
            " Parameter     | Tags                  | Expected          ",
            "               |                       |                   ",
            " int a, int b  | @param a, @param b    |                   ",
            " int a, int b  | @param a              | b                 ",
            " int a, int b  |                       | a, b              ",
        }
    )
    void testMissingParameterTag(String parameter, String tags, String expected) throws IOException, LinterException {
        if (parameter == null) {
            parameter = "";
        }
        if (tags == null) {
            tags = "";
        }
        if (expected == null) {
            expected = "";
        }

        ProblemIterator problems = this.checkIterator(
            makeTestClass("void", parameter, tags.split(", ")),
            PROBLEM_TYPES
        );

        for (String missingParam : expected.split(", ")) {
            if (missingParam.isBlank()) {
                continue;
            }
            assertEqualsMissing(problems.next(), missingParam);
        }

        problems.assertExhausted();
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = {
            " Parameter     | Tags                              | Expected  ",
            " int a         | @param a                          |           ",
            " int a         | @param a, @param b                | b         ",
            " int a         | @param a, @param b, @param c      | b, c      ",
        }
    )
    void testUnknownParameterTag(String parameter, String tags, String expected) throws IOException, LinterException {
        if (parameter == null) {
            parameter = "";
        }
        if (tags == null) {
            tags = "";
        }
        if (expected == null) {
            expected = "";
        }

        ProblemIterator problems = this.checkIterator(
            makeTestClass("void", parameter, tags.split(", ")),
            PROBLEM_TYPES
        );

        for (String missingParam : expected.split(", ")) {
            if (missingParam.isBlank()) {
                continue;
            }
            assertEqualsUnknownParam(problems.next(), missingParam);
        }

        problems.assertExhausted();
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = {
            " Parameter     | Tags          | Expected  ",
            // all valid tags:
            " int a         | @param a      |           ",
            "               | @return       |           ",
            "               | @throws       |           ",
            "               | @exception    |           ",
            "               | @see          |           ",
            "               | @unknown      |           ",
            "               | @deprecated   |           ",
            // invalid tags:
            "               | @version      | version   ",
            "               | @author       | author    ",
            "               | @since        | since     ",
        }
    )
    void testUnknownTag(String parameter, String tags, String expected) throws IOException, LinterException {
        if (parameter == null) {
            parameter = "";
        }
        if (tags == null) {
            tags = "";
        }
        if (expected == null) {
            expected = "";
        }

        ProblemIterator problems = this.checkIterator(
            makeTestClass("void", parameter, tags.split(", ")),
            PROBLEM_TYPES
        );

        for (String missingParam : expected.split(", ")) {
            if (missingParam.isBlank()) {
                continue;
            }
            assertEqualsUnknownTag(problems.next(), missingParam);
        }

        problems.assertExhausted();
    }
}


