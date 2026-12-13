package de.firemage.autograder.core.check.general;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.integrated.ExpressionUtil;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import de.firemage.autograder.core.integrated.TypeUtil;
import spoon.processing.AbstractProcessor;
import spoon.reflect.code.CtBinaryOperator;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtLiteral;

import java.util.Map;
import java.util.Optional;

@ExecutableCheck(reportedProblems = {ProblemType.COMPARE_CHAR_VALUE})
public class CompareCharValue extends IntegratedCheck {
    private static final int MIN_ASCII_VALUE = 1;
    private static final int MAX_ASCII_VALUE = 127;

    private static Optional<Integer> getComparedIntegerValue(CtExpression<?> left, CtExpression<?> right) {
        if (!TypeUtil.isTypeEqualTo(left.getType(), char.class)
            || !(ExpressionUtil.resolveConstant(right) instanceof CtLiteral<?> literal && literal.getValue() instanceof Integer value)) {
            return Optional.empty();
        }

        if (value < MIN_ASCII_VALUE || value > MAX_ASCII_VALUE) {
            return Optional.empty();
        }

        return Optional.of(value);
    }

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        staticAnalysis.processWith(new AbstractProcessor<CtBinaryOperator<?>>() {
            @Override
            public void process(CtBinaryOperator<?> ctBinaryOperator) {
                if (ctBinaryOperator.isImplicit()
                    || !ctBinaryOperator.getPosition().isValidPosition()
                    || !ExpressionUtil.isComparison(ctBinaryOperator.getKind())) {
                    return;
                }

                CtExpression<?> left = ctBinaryOperator.getLeftHandOperand();
                CtExpression<?> right = ctBinaryOperator.getRightHandOperand();

                CtExpression<?> charExpression = left;
                Optional<Integer> number = getComparedIntegerValue(left, right);

                if (number.isEmpty()) {
                    charExpression = right;
                    number = getComparedIntegerValue(right, left);
                }

                if (number.isEmpty()) {
                    return;
                }

                int asciiValue = number.get();

                addLocalProblem(
                    ctBinaryOperator,
                    new LocalizedMessage(
                        "compare-char-value",
                        Map.of(
                            "expression", charExpression,
                            "intValue", asciiValue,
                            "charValue", "" + (char) asciiValue
                        )
                    ),
                    ProblemType.COMPARE_CHAR_VALUE
                );
            }
        });
    }

    @Override
    public Optional<Integer> maximumProblems() {
        return Optional.of(3);
    }
}
