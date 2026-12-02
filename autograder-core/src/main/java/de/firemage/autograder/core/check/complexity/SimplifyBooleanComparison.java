package de.firemage.autograder.core.check.complexity;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import de.firemage.autograder.core.integrated.evaluator.algebra.FoldBooleanComparison;
import de.firemage.autograder.core.integrated.evaluator.fold.Fold;
import spoon.processing.AbstractProcessor;
import spoon.reflect.code.CtBinaryOperator;
import spoon.reflect.code.CtExpression;

import java.util.Map;

@ExecutableCheck(reportedProblems = {ProblemType.SIMPLIFY_BOOLEAN_COMPARISON})
public class SimplifyBooleanComparison extends IntegratedCheck {
    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        Fold fold = FoldBooleanComparison.create();
        staticAnalysis.processWith(new AbstractProcessor<CtBinaryOperator<?>>() {
            @Override
            public void process(CtBinaryOperator<?> expression) {
                if (expression.isImplicit() || !expression.getPosition().isValidPosition()) {
                    return;
                }

                CtExpression<?> suggestion = fold.foldCtBinaryOperator(expression);
                if (suggestion == expression) {
                    return;
                }

                addLocalProblem(
                    expression,
                    new LocalizedMessage("common-reimplementation", Map.of("suggestion", suggestion)),
                    ProblemType.SIMPLIFY_BOOLEAN_COMPARISON
                );
            }
        });
    }
}
