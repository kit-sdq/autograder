package de.firemage.autograder.core.check.complexity;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.integrated.ExpressionUtil;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.StatementUtil;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import de.firemage.autograder.core.integrated.UsesFinder;
import spoon.reflect.code.CtAssignment;
import spoon.reflect.code.CtComment;
import spoon.reflect.code.CtConstructorCall;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtFieldRead;
import spoon.reflect.code.CtFieldWrite;
import spoon.reflect.code.CtInvocation;
import spoon.reflect.code.CtLocalVariable;
import spoon.reflect.code.CtNewClass;
import spoon.reflect.code.CtOperatorAssignment;
import spoon.reflect.code.CtReturn;
import spoon.reflect.code.CtStatement;
import spoon.reflect.code.CtSuperAccess;
import spoon.reflect.code.CtSwitchExpression;
import spoon.reflect.code.CtThisAccess;
import spoon.reflect.code.CtTypeAccess;
import spoon.reflect.code.CtVariableRead;
import spoon.reflect.code.CtVariableWrite;
import spoon.reflect.visitor.CtScanner;

import java.util.Map;

@ExecutableCheck(reportedProblems = {ProblemType.REDUNDANT_VARIABLE})
public class RedundantVariable extends IntegratedCheck {
    private static final int MAX_EXPRESSION_SIZE = 40;

    private static boolean isComplexExpression(CtExpression<?> expression) {
        return expression instanceof CtSwitchExpression<?, ?>
            || (ExpressionUtil.isBoolean(expression) && ExpressionUtil.countBooleanOperators(expression) > 0)
            || expression.toString().length() > MAX_EXPRESSION_SIZE;
    }

    private static boolean isThisOrSuper(CtExpression<?> expression) {
        return expression == null || (expression.getTypeCasts().isEmpty()
            && (expression instanceof CtThisAccess<?> || expression instanceof CtSuperAccess<?>));
    }

    private static boolean isSafeAssignmentTarget(CtExpression<?> target) {
        if (!(target instanceof CtFieldWrite<?> fieldWrite)) {
            return target instanceof CtVariableWrite<?>;
        }

        CtExpression<?> receiver = fieldWrite.getTarget();
        if (isThisOrSuper(receiver)) {
            return true;
        }
        if (!receiver.getTypeCasts().isEmpty()) {
            return false;
        }
        // The receiver will be evaluated before the inlined call.
        if (receiver instanceof CtFieldRead<?> fieldRead) {
            return !fieldRead.getVariable().isStatic() && fieldRead.getVariable().isFinal()
                && isThisOrSuper(fieldRead.getTarget());
        }
        return receiver instanceof CtVariableRead<?> || receiver instanceof CtTypeAccess<?>;
    }

    private void checkVariableRead(CtStatement statement, CtVariableRead<?> read) {
        if (!read.getTypeCasts().isEmpty()
            || !(read.getVariable().getDeclaration() instanceof CtLocalVariable<?> local)
            || !local.getAnnotations().isEmpty()
            || local.getDefaultExpression() == null) {
            return;
        }

        CtExpression<?> initializer = local.getDefaultExpression();
        if (statement instanceof CtAssignment<?, ?> assignment) {
            // Keep the initializer in the same assignment context, including target typing.
            if (!(initializer instanceof CtInvocation<?> || initializer instanceof CtConstructorCall<?> && !(initializer instanceof CtNewClass<?>))
                || local.isInferred()
                || local.getType() == null
                || !local.getType().equals(assignment.getAssigned().getType())) {
                return;
            }
        } else if (isComplexExpression(initializer)) {
            return;
        }

        CtStatement previousStatement = StatementUtil.getPreviousStatement(statement).orElse(null);
        while (previousStatement instanceof CtComment) {
            previousStatement = StatementUtil.getPreviousStatement(previousStatement).orElse(null);
        }
        if (previousStatement != local || UsesFinder.variableUses(local).hasAnyMatch(use -> use != read)) {
            return;
        }

        CtStatement suggestion = statement.clone();
        CtExpression<?> replacedRead = suggestion.getValueByRole(read.getRoleInParent());
        replacedRead.replace(initializer.clone());
        this.addLocalProblem(
            statement,
            new LocalizedMessage(
                "redundant-variable",
                Map.of("name", local.getSimpleName(), "suggestion", suggestion.toString())
            ),
            ProblemType.REDUNDANT_VARIABLE
        );
    }

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        staticAnalysis.getModel().getRootPackage().accept(new CtScanner() {
            @Override
            public <T, A extends T> void visitCtAssignment(CtAssignment<T, A> assignment) {
                if (!assignment.isImplicit() && assignment.getPosition().isValidPosition()
                    && !(assignment instanceof CtOperatorAssignment<?, ?>)
                    && assignment.getAssignment() instanceof CtVariableRead<?> read
                    && isSafeAssignmentTarget(assignment.getAssigned())) {
                    checkVariableRead(assignment, read);
                }
                super.visitCtAssignment(assignment);
            }

            @Override
            public <T> void visitCtLocalVariable(CtLocalVariable<T> local) {
                if (!local.isImplicit() && local.getPosition().isValidPosition()
                    && local.getDefaultExpression() instanceof CtVariableRead<?> read) {
                    checkVariableRead(local, read);
                }
                super.visitCtLocalVariable(local);
            }

            @Override
            public <T> void visitCtReturn(CtReturn<T> returnStatement) {
                if (!returnStatement.isImplicit() && returnStatement.getPosition().isValidPosition()
                    && returnStatement.getReturnedExpression() instanceof CtVariableRead<?> read) {
                    checkVariableRead(returnStatement, read);
                }
                super.visitCtReturn(returnStatement);
            }
        });
    }
}
