package de.firemage.autograder.core.check.api;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;

import de.firemage.autograder.core.integrated.ExpressionUtil;
import de.firemage.autograder.core.integrated.ForLoopRange;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.MethodUtil;
import de.firemage.autograder.core.integrated.StatementUtil;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import de.firemage.autograder.core.integrated.TypeUtil;
import de.firemage.autograder.core.integrated.VariableUtil;
import spoon.processing.AbstractProcessor;
import spoon.reflect.code.BinaryOperatorKind;
import spoon.reflect.code.CtBinaryOperator;
import spoon.reflect.code.CtCase;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtFor;
import spoon.reflect.code.CtInvocation;
import spoon.reflect.code.CtLiteral;
import spoon.reflect.code.CtOperatorAssignment;
import spoon.reflect.code.CtStatement;
import spoon.reflect.code.CtSynchronized;
import spoon.reflect.code.CtVariableAccess;
import spoon.reflect.declaration.CtAnnotation;
import spoon.reflect.declaration.CtAnnotationMethod;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtVariable;
import spoon.reflect.visitor.filter.VariableAccessFilter;

import java.util.List;
import java.util.Map;

@ExecutableCheck(reportedProblems = { ProblemType.COMMON_REIMPLEMENTATION_STRING_REPEAT })
public class StringRepeat extends IntegratedCheck {
    private void checkRepeatedLiteral(CtLiteral<?> literal) {
        if (!(literal.getValue() instanceof String value) || !literal.getTypeCasts().isEmpty()
            || !canReplaceLiteral(literal)) {
            return;
        }

        for (int length = 1; length <= value.length() / 2; length++) {
            if (value.length() % length == 0 && value.regionMatches(length, value, 0, value.length() - length)) {
                var unit = literal.getFactory().createLiteral(value.substring(0, length));
                String suggestion = "%s.repeat(%d)".formatted(unit, value.length() / length);
                this.addLocalProblem(literal, new LocalizedMessage("common-reimplementation", Map.of("suggestion", suggestion)),
                    ProblemType.COMMON_REIMPLEMENTATION_STRING_REPEAT);
                return;
            }
        }
    }

    private static boolean canReplaceLiteral(CtLiteral<?> literal) {
        for (CtElement expression = literal; expression instanceof CtExpression<?>; expression = expression.getParent()) {
            CtElement parent = expression.getParent();
            if (parent instanceof CtAnnotation<?> || parent instanceof CtAnnotationMethod<?>
                || (parent instanceof CtCase<?> ctCase && ctCase.getCaseExpressions().contains(expression))
                // A final variable's initializer can make it a constant used elsewhere.
                || (parent instanceof CtVariable<?> variable && variable.isFinal())) {
                return false;
            }
            // String literals are interned, so identity comparisons and monitor locks can depend on them.
            if (parent instanceof CtSynchronized
                || (parent instanceof CtBinaryOperator<?> binary
                    && (binary.getKind() == BinaryOperatorKind.EQ || binary.getKind() == BinaryOperatorKind.NE))) {
                return false;
            }
        }
        return true;
    }

    private void checkStringRepeat(CtFor ctFor) {
        ForLoopRange forLoopRange = ForLoopRange.fromCtFor(ctFor).orElse(null);

        List<CtStatement> statements = StatementUtil.getEffectiveStatements(ctFor.getBody());
        if (statements.size() != 1 || forLoopRange == null) {
            return;
        }

        if (statements.getFirst() instanceof CtInvocation<?> invocation) {
            this.checkBuilderRepeat(ctFor, forLoopRange, invocation);
            return;
        }

        // lhs += rhs
        if (statements.get(0) instanceof CtOperatorAssignment<?, ?> ctAssignment
            && ctAssignment.getKind() == BinaryOperatorKind.PLUS) {
            CtExpression<?> lhs = ctAssignment.getAssigned();
            if (!TypeUtil.isTypeEqualTo(lhs.getType(), String.class)) {
                return;
            }

            CtExpression<?> rhs = ExpressionUtil.resolveCtExpression(ctAssignment.getAssignment());
            // return if the for loop uses the loop variable (would not be a simple repetition)
            if (!ctAssignment.getElements(new VariableAccessFilter<>(forLoopRange.loopVariable())).isEmpty()) {
                return;
            }

            // return if the rhs uses the lhs: lhs += rhs + lhs
            if (lhs instanceof CtVariableAccess<?> ctVariableAccess && !rhs.getElements(new VariableAccessFilter<>(ctVariableAccess.getVariable())).isEmpty()) {
                return;
            }

            this.addLocalProblem(
                ctFor,
                new LocalizedMessage(
                    "common-reimplementation",
                    Map.of(
                        // string.repeat(count)
                        "suggestion", "%s += %s".formatted(
                            lhs,
                            rhs.getFactory().createInvocation(
                                rhs.clone(),
                                rhs.getFactory().Type().get(java.lang.String.class)
                                    .getMethod("repeat", rhs.getFactory().createCtTypeReference(int.class))
                                    .getReference()
                                    .clone(),
                                forLoopRange.length().clone()
                            ))
                    )
                ),
                ProblemType.COMMON_REIMPLEMENTATION_STRING_REPEAT
            );
        }
    }

    private void checkBuilderRepeat(CtFor loop, ForLoopRange range, CtInvocation<?> invocation) {
        if (!ExpressionUtil.isIntegerLiteral(range.start(), 0)
            || !(loop.getExpression() instanceof CtBinaryOperator<?> condition)
            || condition.getKind() != BinaryOperatorKind.LT
            || !isPrimitiveValue(range.end(), int.class)
            || !VariableUtil.isLocalOrParameterRead(invocation.getTarget())
            || !MethodUtil.isSignatureEqualTo(invocation.getExecutable(), StringBuilder.class, "append", char.class)) {
            return;
        }

        CtExpression<?> character = invocation.getArguments().getFirst();
        if (!isPrimitiveValue(character, char.class)
            || !invocation.getElements(new VariableAccessFilter<>(range.loopVariable())).isEmpty()) {
            return;
        }

        CtExpression<?> count = range.end();
        String call = this.getRoot().getVersion().getVersionNumber() >= 21
            ? "%s.repeat(%s, %s)".formatted(invocation.getTarget(), character, count)
            : "%s.append(String.valueOf(%s).repeat(%s))".formatted(invocation.getTarget(), character, count);

        // A loop with no iterations does not access the builder, even if it is null.
        String suggestion = "if (%s > 0) { %s; }".formatted(count, call);
        if (count instanceof CtLiteral<?> literal && literal.getValue() instanceof Integer value) {
            if (value <= 0) {
                return;
            }
            suggestion = call;
        }
        this.addLocalProblem(loop, new LocalizedMessage("common-reimplementation", Map.of("suggestion", suggestion)),
            ProblemType.COMMON_REIMPLEMENTATION_STRING_REPEAT);
    }

    private static boolean isPrimitiveValue(CtExpression<?> expression, Class<?> type) {
        return expression.getType() != null && TypeUtil.isTypeEqualTo(expression.getType(), type)
            && expression.getTypeCasts().isEmpty()
            && (expression instanceof CtLiteral<?> || VariableUtil.isLocalOrParameterRead(expression));
    }

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        if (this.getRoot().getVersion().getVersionNumber() < 11) {
            return;
        }
        staticAnalysis.processWith(new AbstractProcessor<CtFor>() {
            @Override
            public void process(CtFor ctFor) {
                if (ctFor.isImplicit() || !ctFor.getPosition().isValidPosition()) {
                    return;
                }

                checkStringRepeat(ctFor);
            }
        });
        staticAnalysis.processWith(new AbstractProcessor<CtLiteral<?>>() {
            @Override
            public void process(CtLiteral<?> literal) {
                if (!literal.isImplicit() && literal.getPosition().isValidPosition()) {
                    checkRepeatedLiteral(literal);
                }
            }
        });
    }
}
