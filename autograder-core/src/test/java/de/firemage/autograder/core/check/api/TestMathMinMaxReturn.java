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

class TestMathMinMaxReturn extends AbstractCheckTest {
    @Test
    void suggestsMinAndMaxWithTheRequiredReturnType() throws LinterException, IOException {
        ProblemIterator problems = this.checkIterator(StringSourceInfo.fromSourceString("Main", """
            public class Main {
                static int cap(long a) {
                    if (a >= Integer.MAX_VALUE) {
                        return Integer.MAX_VALUE;
                    } else {
                        return (int) a;
                    }
                }

                static long max(int a, long b) {
                    if (a <= b) return b;
                    return a;
                }

                static short min(short a, short b) {
                    if (a < b) return a;
                    else return b;
                }

                static int compareCasts(long a, int b) {
                    if ((int) a > b) return (int) a;
                    else return b;
                }

                static byte compareAndNarrow(long a, int b) {
                    if ((int) a >= b) return (byte) (int) a;
                    else return (byte) b;
                }
            }
            """), List.of(ProblemType.COMMON_REIMPLEMENTATION_MAX_MIN));

        for (String suggestion : List.of(
            "return (int) Math.min(a, Integer.MAX_VALUE);",
            "return Math.max(a, b);",
            "return (short) Math.min(a, b);",
            "return Math.max((int) a, b);",
            "return (byte) Math.max((int) a, b);"
        )) {
            assertEquals(
                this.linter.translateMessage(new LocalizedMessage("common-reimplementation", Map.of("suggestion", suggestion))),
                this.linter.translateMessage(problems.next().getExplanation())
            );
        }
        problems.assertExhausted();
    }

    @Test
    void skipsReturnsWhenTheReplacementCouldChangeBehavior() throws LinterException, IOException {
        this.checkIterator(StringSourceInfo.fromSourceString("Main", """
            public class Main {
                static volatile int limit;

                static long intermediateCast(long a, long b) {
                    if (a > b) return (int) a;
                    else return b;
                }

                static Integer boxed(int a, Integer b) {
                    if (a <= b) return a;
                    else return b;
                }

                static double floatingPoint(double a, double b) {
                    if (a < b) return a;
                    else return b;
                }

                static int repeatedCall(int a) {
                    if (Integer.signum(a) < a) return Integer.signum(a);
                    else return a;
                }

                static int repeatedFieldRead(int a) {
                    if (a < limit) return a;
                    else return limit;
                }

                static int sameOperand(int a, int b) {
                    if (a < b) return a;
                    else return a;
                }
            }
            """), List.of(ProblemType.COMMON_REIMPLEMENTATION_MAX_MIN)).assertExhausted();
    }
}
