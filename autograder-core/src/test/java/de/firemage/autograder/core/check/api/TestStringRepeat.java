package de.firemage.autograder.core.check.api;

import de.firemage.autograder.api.LinterException;
import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.Problem;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.AbstractCheckTest;import de.firemage.autograder.core.file.StringSourceInfo;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestStringRepeat extends AbstractCheckTest {
    private static final List<ProblemType> PROBLEM_TYPES = List.of(ProblemType.COMMON_REIMPLEMENTATION_STRING_REPEAT);

    private void assertReimplementation(Problem problem, String suggestion) {
        assertEquals(
            this.linter.translateMessage(
                new LocalizedMessage(
                    "common-reimplementation",
                    Map.of("suggestion", suggestion)
                )),
            this.linter.translateMessage(problem.getExplanation())
        );
    }

    @Test
    void testRepeatedLiterals() throws LinterException, IOException {
        var problems = this.checkIterator(StringSourceInfo.fromSourceString("Test", """
            public class Test {
                String[] strings() {
                    return new String[] {"0000", "abcabcabc", "\\n\\n\\n", "abcab", "", "a", \"""
                        line
                        line
                        \"""};
                }
            }
            """), PROBLEM_TYPES);

        assertReimplementation(problems.next(), "\"0\".repeat(4)");
        assertReimplementation(problems.next(), "\"abc\".repeat(3)");
        assertReimplementation(problems.next(), "\"\\n\".repeat(3)");
        assertReimplementation(problems.next(), "\"line\\n\".repeat(2)");
        problems.assertExhausted();
    }

    @Test
    void testCompileTimeConstants() throws LinterException, IOException {
        var problems = this.checkIterator(StringSourceInfo.fromSourceString("Test", """
            @Test.Label("xxxx")
            public class Test {
                private static final String ZEROS = "0000";

                @interface Label {
                    String value() default "aaaa";
                }

                int classify(String value) {
                    final String stars = "****";
                    return switch (value) {
                        case ZEROS, "!" + "1111", stars -> 1;
                        default -> 0;
                    };
                }
            }
            """), PROBLEM_TYPES);

        problems.assertExhausted();
    }

    @Test
    void testLiteralIdentity() throws LinterException, IOException {
        var problems = this.checkIterator(StringSourceInfo.fromSourceString("Test", """
            public class Test {
                boolean same(String value) {
                    synchronized ("1111") {
                        return value == "2222";
                    }
                }
            }
            """), PROBLEM_TYPES);

        problems.assertExhausted();
    }

    @Test
    void testSimpleStringRepeat() throws LinterException, IOException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                public class Test {
                    private static String repeat(String s, int n) {
                        String result = "";

                        for (int i = 0; i < n; i++) {
                            result += s;
                        }

                        return result;
                    }
                }
                """
        ), PROBLEM_TYPES);

        assertReimplementation(problems.next(), "result += s.repeat(n)");
        problems.assertExhausted();
    }

    @Test
    void testRepeatCharacterInBuilder() throws LinterException, IOException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                public class Test {
                    void append(StringBuilder sb, char c, int count) {
                        for (int i = 0; i < count; i++) {
                            sb.append(c);
                        }
                        for (int i = 0; i < 3; i++) {
                            sb.append('x');
                        }
                        for (int i = 0; i < count; i++) {
                            sb.append(nextCharacter());
                        }
                        for (int i = 0; i < count; i++) {
                            sb.append(i);
                        }
                    }
                    char nextCharacter() {
                        return 'x';
                    }
                }
                """
        ), PROBLEM_TYPES);

        assertReimplementation(problems.next(), "if (count > 0) { sb.repeat(c, count); }");
        assertReimplementation(problems.next(), "sb.repeat('x', 3)");
        problems.assertExhausted();
    }

    @Test
    void testStringRepeatWithCustomStart() throws LinterException, IOException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                public class Test {
                    private static String repeat(String s, int n, int start) {
                        String result = "";

                        for (int i = start; i <= n; i++) {
                            result += s;
                        }

                        return result;
                    }
                }
                """
        ), PROBLEM_TYPES);

        assertReimplementation(problems.next(), "result += s.repeat(n + 1 - start)");
        problems.assertExhausted();
    }
}


