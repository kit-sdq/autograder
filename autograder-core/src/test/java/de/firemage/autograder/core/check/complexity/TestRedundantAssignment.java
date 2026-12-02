package de.firemage.autograder.core.check.complexity;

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

class TestRedundantAssignment extends AbstractCheckTest {
    private static final List<ProblemType> PROBLEM_TYPES = List.of(ProblemType.REDUNDANT_ASSIGNMENT);

    void assertEqualsRedundant(Problem problem, String variable) {
        assertEquals(
            this.linter.translateMessage(new LocalizedMessage(
                "redundant-assignment",
                Map.of("variable", variable)
            )),
            this.linter.translateMessage(problem.getExplanation())
        );
    }

    @Test
    void testMotivation() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                public class Test {
                    public void test() {
                        int a = 5;
                        
                        System.out.println(a);
                        
                        a = 3;
                    }
                }
                """
        ), PROBLEM_TYPES);


        assertEqualsRedundant(problems.next(), "a");

        problems.assertExhausted();
    }

    @Test
    void testInLoop() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                public class Test {
                    public void test() {
                        int a = 5;
                        for (int i = 0; i < 5; i++) {
                            System.out.println(a);
                            a = i * 2;
                        }
                    }
                }
                """
        ), PROBLEM_TYPES);

        problems.assertExhausted();
    }

    @Test
    void testImmediatelyOverwrittenArrayElement() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                public class Test {
                    private static final int INDEX = 0;
                    private final int[] statusValues = new int[1];

                    void assign(int attack, int defense) {
                        statusValues[INDEX] = attack;
                        statusValues[INDEX] = defense;
                        statusValues[INDEX] = next();
                        statusValues[INDEX] = defense;
                        System.out.println(statusValues[INDEX]);
                        statusValues[INDEX] = attack;
                        statusValues[INDEX] += defense;
                    }

                    void readBetweenAssignments(int[] values, int index) {
                        values[index] = 1;
                        values[index] = values[index] + 1;
                    }

                    private int next() {
                        return statusValues[INDEX];
                    }
                }
                """
        ), PROBLEM_TYPES);

        assertEquals(6, problems.next().getPosition().startLine());
        problems.assertExhausted();
    }

    @Test
    void testAllowedAssignment() throws IOException, LinterException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString(
            "Test",
            """
                public class Test {
                    public void test() {
                        int a = 5;
                        a = 3;

                        System.out.println(a);
                    }
                }
                """
        ), PROBLEM_TYPES);

        problems.assertExhausted();
    }
}


