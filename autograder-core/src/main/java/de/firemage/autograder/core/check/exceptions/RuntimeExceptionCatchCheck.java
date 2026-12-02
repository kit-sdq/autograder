package de.firemage.autograder.core.check.exceptions;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.StatementUtil;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import spoon.processing.AbstractProcessor;
import spoon.reflect.code.CtCatch;
import spoon.reflect.code.CtStatement;
import spoon.reflect.code.CtThrow;
import spoon.reflect.reference.CtTypeReference;

import java.util.List;
import java.util.Map;

@ExecutableCheck(reportedProblems = {ProblemType.RUNTIME_EXCEPTION_CAUGHT})
public class RuntimeExceptionCatchCheck extends IntegratedCheck {
    private static final List<String> ALLOWED_EXCEPTIONS = List.of("java.lang.NumberFormatException");

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        staticAnalysis.processWith(new AbstractProcessor<CtCatch>() {
            @Override
            public void process(CtCatch ctCatch) {
                if (ctCatch.isImplicit() || !ctCatch.getPosition().isValidPosition()) {
                    return;
                }

                List<CtStatement> statements = StatementUtil.getEffectiveStatements(ctCatch.getBody());
                // catching an exception to throw another is okay
                if (statements.size() == 1 && statements.get(0) instanceof CtThrow) {
                    return;
                }

                CtTypeReference<?> runtimeException = ctCatch.getFactory().createCtTypeReference(RuntimeException.class);
                for (CtTypeReference<?> type : ctCatch.getParameter().getMultiTypes()) {
                    if (!type.isSubtypeOf(runtimeException) || ALLOWED_EXCEPTIONS.contains(type.getQualifiedName())
                        || ExceptionControlFlowCheck.shouldNeverBeCaught(type)) {
                        continue;
                    }

                    addLocalProblem(
                        ExceptionControlFlowCheck.catchLocation(ctCatch, type),
                        new LocalizedMessage(
                            "runtime-exception-caught",
                            Map.of("exception", type.getSimpleName())
                        ),
                        ProblemType.RUNTIME_EXCEPTION_CAUGHT
                    );
                }
            }
        });
    }
}
