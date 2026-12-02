package de.firemage.autograder.core.check.complexity;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.check.unnecessary.UnusedCodeElementCheck;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.StatementUtil;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import de.firemage.autograder.core.integrated.UsesFinder;
import de.firemage.autograder.core.integrated.VariableUtil;
import spoon.processing.AbstractProcessor;
import spoon.reflect.code.CtArrayWrite;
import spoon.reflect.code.CtAssignment;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtFieldRead;
import spoon.reflect.code.CtLiteral;
import spoon.reflect.code.CtLocalVariable;
import spoon.reflect.code.CtOperatorAssignment;
import spoon.reflect.code.CtStatement;
import spoon.reflect.code.CtStatementList;
import spoon.reflect.code.CtThisAccess;
import spoon.reflect.code.CtTypeAccess;
import spoon.reflect.code.CtVariableRead;
import spoon.reflect.code.CtVariableWrite;
import spoon.reflect.declaration.CtField;
import spoon.reflect.declaration.CtMethod;
import spoon.reflect.reference.CtLocalVariableReference;


import java.util.List;
import java.util.Map;

@ExecutableCheck(reportedProblems = { ProblemType.REDUNDANT_ASSIGNMENT })
public class RedundantAssignment extends IntegratedCheck {
    private static boolean isStableValue(CtExpression<?> expression) {
        if (!expression.getTypeCasts().isEmpty()) {
            return false;
        }
        if (expression instanceof CtFieldRead<?> read) {
            CtField<?> field = read.getVariable().getDeclaration();
            return field != null && field.isFinal()
                && (read.getTarget() instanceof CtThisAccess<?>
                    || (read.getTarget() instanceof CtTypeAccess<?> && field.getDefaultExpression() instanceof CtLiteral<?>));
        }
        return expression instanceof CtLiteral<?> || VariableUtil.isLocalOrParameterRead(expression);
    }

    private static boolean isPrimitiveValue(CtExpression<?> expression) {
        return expression.getType() != null && expression.getType().isPrimitive() && isStableValue(expression);
    }

    private void checkOverwrittenArrayAssignment(CtAssignment<?, ?> assignment, CtArrayWrite<?> target) {
        var following = StatementUtil.getNextStatements(assignment);
        // Restrict both writes to the same stable location and values that cannot have side effects or throw.
        if (following.isEmpty()
            || !(following.getFirst() instanceof CtAssignment<?, ?> next)
            || next instanceof CtOperatorAssignment<?, ?>
            || !target.equals(next.getAssigned())
            || target.getType() == null || !target.getType().isPrimitive()
            || !isStableValue(target.getTarget())
            || !isPrimitiveValue(target.getIndexExpression())
            || !isPrimitiveValue(assignment.getAssignment())
            || !isPrimitiveValue(next.getAssignment())) {
            return;
        }
        this.reportRedundantAssignment(assignment, target.toString());
    }

    private void reportRedundantAssignment(CtAssignment<?, ?> assignment, String variable) {
        this.addLocalProblem(assignment, new LocalizedMessage("redundant-assignment", Map.of("variable", variable)),
            ProblemType.REDUNDANT_ASSIGNMENT);
    }

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        staticAnalysis.processWith(new AbstractProcessor<CtAssignment<?, ?>>() {
            @Override
            public void process(CtAssignment<?, ?> ctAssignment) {
                if (ctAssignment.isImplicit()
                    || !ctAssignment.getPosition().isValidPosition()) {
                    return;
                }

                if (ctAssignment.getAssigned() instanceof CtArrayWrite<?> target) {
                    if (!(ctAssignment instanceof CtOperatorAssignment<?, ?>)) {
                        checkOverwrittenArrayAssignment(ctAssignment, target);
                    }
                    return;
                }

                if (!(ctAssignment.getAssigned() instanceof CtVariableWrite<?> ctVariableWrite)
                    || !(ctVariableWrite.getVariable() instanceof CtLocalVariableReference<?> ctLocalVariableReference)) {
                    return;
                }

                if (!(ctAssignment.getParent() instanceof CtStatementList)
                    || ctLocalVariableReference.getDeclaration() == null
                    || !(ctAssignment.getParent().getParent() instanceof CtMethod<?>)) {
                    return;
                }

                List<CtStatement> followingStatements = StatementUtil.getNextStatements(ctAssignment);

                CtLocalVariable<?> ctLocalVariable = ctLocalVariableReference.getDeclaration();

                if (UnusedCodeElementCheck.isConsideredUnused(ctLocalVariable, staticAnalysis.getCodeModel())) {
                    return;
                }

                if (followingStatements.stream().noneMatch(statement ->
                        UsesFinder.variableUses(ctLocalVariable).ofType(CtVariableRead.class).nestedIn(statement).hasAny())
                ) {
                    reportRedundantAssignment(ctAssignment, ctLocalVariable.getSimpleName());
                }
            }
        });
    }
}
