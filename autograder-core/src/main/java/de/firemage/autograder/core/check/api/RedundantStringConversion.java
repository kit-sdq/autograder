package de.firemage.autograder.core.check.api;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.integrated.ExpressionUtil;
import de.firemage.autograder.core.integrated.FactoryUtil;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.MethodUtil;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import spoon.processing.AbstractProcessor;
import spoon.reflect.code.BinaryOperatorKind;
import spoon.reflect.code.CtBinaryOperator;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtInvocation;
import spoon.reflect.code.CtTypeAccess;
import spoon.reflect.declaration.CtElement;

import java.util.Map;

@ExecutableCheck(reportedProblems = {ProblemType.REDUNDANT_STRING_CONVERSION})
public class RedundantStringConversion extends IntegratedCheck {
    private static CtExpression<?> getConvertedPrimitive(CtExpression<?> expression) {
        if (!(expression instanceof CtInvocation<?> invocation)
            || !(invocation.getTarget() instanceof CtTypeAccess<?>)
            || !invocation.getTypeCasts().isEmpty()
            || invocation.getArguments().size() != 1) {
            return null;
        }

        CtExpression<?> argument = invocation.getArguments().getFirst();
        var type = ExpressionUtil.getExpressionType(argument);
        if (type == null || !type.isPrimitive()) {
            return null;
        }

        var executable = invocation.getExecutable();
        var owner = executable.getDeclaringType();
        var stringType = invocation.getFactory().Type().stringType();
        // Require an exact primitive overload. Integer.toString(c) formats a char as a number after widening.
        if (stringType.equals(owner)) {
            return MethodUtil.isSignatureEqualTo(executable, stringType, "valueOf", type) ? argument : null;
        }
        return type.box().equals(owner) && MethodUtil.isSignatureEqualTo(executable, stringType, "toString", type)
            ? argument : null;
    }

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        staticAnalysis.processWith(new AbstractProcessor<CtBinaryOperator<?>>() {
            @Override
            public void process(CtBinaryOperator<?> expression) {
                if (expression.isImplicit() || !expression.getPosition().isValidPosition()) {
                    return;
                }

                if (expression.getKind() != BinaryOperatorKind.PLUS || !expression.getTypeCasts().isEmpty()) {
                    return;
                }

                CtExpression<?> left = expression.getLeftHandOperand();
                CtExpression<?> right = expression.getRightHandOperand();
                var stringType = expression.getFactory().Type().stringType();
                CtExpression<?> leftPrimitive = getConvertedPrimitive(left);
                // Keep a String operand when both sides convert primitives.
                if (leftPrimitive != null && stringType.equals(ExpressionUtil.getExpressionType(right))) {
                    reportConversion(expression, leftPrimitive, right);
                    return;
                }

                CtExpression<?> rightPrimitive = getConvertedPrimitive(right);
                if (rightPrimitive != null && stringType.equals(ExpressionUtil.getExpressionType(left))) {
                    reportConversion(expression, left, rightPrimitive);
                }
            }
        });
    }

    private void reportConversion(CtElement ctElement, CtExpression<?> left, CtExpression<?> right) {
        var suggestion = FactoryUtil.createBinaryOperator(left, right, BinaryOperatorKind.PLUS);
        this.addLocalProblem(
            ctElement,
            new LocalizedMessage("common-reimplementation", Map.of("suggestion", suggestion)),
            ProblemType.REDUNDANT_STRING_CONVERSION
        );
    }
}
