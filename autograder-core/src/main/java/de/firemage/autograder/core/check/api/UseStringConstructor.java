package de.firemage.autograder.core.check.api;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.integrated.ExpressionUtil;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.MethodUtil;
import de.firemage.autograder.core.integrated.StatementUtil;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import de.firemage.autograder.core.integrated.TypeUtil;
import de.firemage.autograder.core.integrated.VariableUtil;
import spoon.processing.AbstractProcessor;
import spoon.reflect.code.BinaryOperatorKind;
import spoon.reflect.code.CtConstructorCall;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtForEach;
import spoon.reflect.code.CtInvocation;
import spoon.reflect.code.CtLocalVariable;
import spoon.reflect.code.CtOperatorAssignment;
import spoon.reflect.code.CtReturn;
import spoon.reflect.code.CtStatement;
import spoon.reflect.code.CtVariableRead;
import spoon.reflect.code.CtVariableWrite;
import spoon.reflect.reference.CtArrayTypeReference;
import spoon.reflect.reference.CtLocalVariableReference;
import spoon.reflect.reference.CtParameterReference;

import java.util.List;
import java.util.Map;

@ExecutableCheck(reportedProblems = { ProblemType.USE_STRING_CONSTRUCTOR })
public class UseStringConstructor extends IntegratedCheck {
    private static boolean readsVariable(CtExpression<?> expression, CtLocalVariable<?> variable) {
        return expression instanceof CtVariableRead<?> read
            && read.getTypeCasts().isEmpty()
            && read.getVariable().getDeclaration() == variable;
    }

    private static boolean appendsCharacter(
        CtInvocation<?> invocation, CtLocalVariable<?> character, CtExpression<?> returned
    ) {
        if (!MethodUtil.isSignatureEqualTo(invocation.getExecutable(), StringBuilder.class, "append", char.class)
            || !readsVariable(invocation.getArguments().getFirst(), character)
            || !(invocation.getTarget() instanceof CtVariableRead<?> builder)) {
            return false;
        }

        var reference = builder.getVariable();
        return (reference instanceof CtLocalVariableReference<?> || reference instanceof CtParameterReference<?>)
            && builder.getTypeCasts().isEmpty()
            && builder.getType() != null
            && TypeUtil.isTypeEqualTo(builder.getType(), StringBuilder.class)
            && canAppendWithEmptyArray(builder, returned);
    }

    private static boolean canAppendWithEmptyArray(CtVariableRead<?> target, CtExpression<?> returned) {
        // An empty array would otherwise skip the call entirely.
        if (target.getVariable().getDeclaration() instanceof CtLocalVariable<?> builder
            && VariableUtil.getEffectivelyFinalExpression(builder).orElse(null) instanceof CtConstructorCall<?>) {
            return true;
        }
        return returned instanceof CtInvocation<?> invocation
            && target.equals(invocation.getTarget())
            && MethodUtil.isSignatureEqualTo(invocation.getExecutable(), String.class, "toString");
    }

    private static boolean returnsAccumulatedString(CtForEach loop, CtOperatorAssignment<?, ?> assignment, CtExpression<?> returned) {
        if (assignment.getKind() != BinaryOperatorKind.PLUS
            || !readsVariable(assignment.getAssignment(), loop.getVariable())
            || !(assignment.getAssigned() instanceof CtVariableWrite<?> resultWrite)) {
            return false;
        }

        return StatementUtil.getPreviousStatement(loop).orElse(null) instanceof CtLocalVariable<?> result
            && resultWrite.getVariable().getDeclaration() == result
            && result.getAnnotations().isEmpty()
            && TypeUtil.isTypeEqualTo(result.getType(), String.class)
            && ExpressionUtil.isStringLiteral(result.getDefaultExpression(), "")
            && readsVariable(returned, result);
    }

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        staticAnalysis.processWith(new AbstractProcessor<CtForEach>() {
            @Override
            public void process(CtForEach loop) {
                var arrayType = ExpressionUtil.getExpressionType(loop.getExpression());
                if (loop.isImplicit() || !loop.getPosition().isValidPosition()
                    || !(arrayType instanceof CtArrayTypeReference<?> array)
                    || !TypeUtil.isTypeEqualTo(array.getComponentType(), char.class)
                    || !TypeUtil.isTypeEqualTo(loop.getVariable().getType(), char.class)) {
                    return;
                }

                List<CtStatement> body = StatementUtil.getEffectiveStatements(loop.getBody());
                if (body.size() != 1) {
                    return;
                }

                String conversion = "new String(%s)".formatted(loop.getExpression());
                CtStatement next = StatementUtil.getNextStatements(loop).stream().findFirst().orElse(null);
                CtExpression<?> returned = next instanceof CtReturn<?> returnStatement ? returnStatement.getReturnedExpression() : null;
                String suggestion;
                if (body.getFirst() instanceof CtInvocation<?> append && appendsCharacter(append, loop.getVariable(), returned)) {
                    suggestion = "%s.append(%s)".formatted(append.getTarget(), conversion);
                } else if (body.getFirst() instanceof CtOperatorAssignment<?, ?> assignment
                    && returnsAccumulatedString(loop, assignment, returned)) {
                    suggestion = "return " + conversion;
                } else {
                    return;
                }

                addLocalProblem(loop, new LocalizedMessage("common-reimplementation", Map.of("suggestion", suggestion)),
                    ProblemType.USE_STRING_CONSTRUCTOR);
            }
        });
    }
}
