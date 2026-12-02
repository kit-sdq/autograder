package de.firemage.autograder.core.check.exceptions;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import de.firemage.autograder.core.integrated.TypeUtil;
import spoon.reflect.code.CtCatch;
import spoon.reflect.code.CtThrow;
import spoon.reflect.code.CtTry;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.reference.CtTypeReference;
import spoon.reflect.visitor.CtScanner;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;

@ExecutableCheck(reportedProblems = {ProblemType.EXCEPTION_CAUGHT_IN_SURROUNDING_BLOCK, ProblemType.EXCEPTION_SHOULD_NEVER_BE_CAUGHT})
public class ExceptionControlFlowCheck extends IntegratedCheck {
    static boolean shouldNeverBeCaught(CtTypeReference<?> type) {
        return TypeUtil.isTypeEqualTo(
            type,
            NullPointerException.class,
            ArithmeticException.class,
            ArrayIndexOutOfBoundsException.class,
            ArrayStoreException.class,
            ClassCastException.class,
            IndexOutOfBoundsException.class,
            NegativeArraySizeException.class,
            StringIndexOutOfBoundsException.class
        ) || type.isSubtypeOf(type.getFactory().createCtTypeReference(Error.class));
    }

    static CtElement catchLocation(CtCatch catchBlock, CtTypeReference<?> type) {
        return catchBlock.getParameter().getMultiTypes().size() > 1 && type.getPosition().isValidPosition()
            ? type
            : catchBlock.getParameter();
    }

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        staticAnalysis.getModel().getRootPackage().accept(new CtScanner() {
            @Override
            public void visitCtTry(CtTry ctTry) {
                Collection<CtTypeReference<?>> thrownExceptions = new ArrayList<>();
                ctTry.getBody().accept(new CtScanner() {
                    @Override
                    public void visitCtThrow(CtThrow throwStatement) {
                        thrownExceptions.add(throwStatement.getThrownExpression().getType());
                        super.visitCtThrow(throwStatement);
                    }
                });

                for (CtCatch catchBlock : ctTry.getCatchers()) {
                    var caughtException = catchBlock.getParameter().getType();
                    if (thrownExceptions.stream()
                        .anyMatch(e -> e.getQualifiedName().equals(caughtException.getQualifiedName()))
                        || thrownExceptions.stream().anyMatch(e -> e.isSubtypeOf(caughtException))) {
                        addLocalProblem(
                            catchBlock.getParameter(),
                            new LocalizedMessage(
                                "exception-controlflow-caught",
                                Map.of("exception", caughtException.getSimpleName())
                            ),
                            ProblemType.EXCEPTION_CAUGHT_IN_SURROUNDING_BLOCK
                        );
                    }
                }

                super.visitCtTry(ctTry);
            }

            @Override
            public void visitCtCatch(CtCatch ctCatch) {
                if (ctCatch.isImplicit() || !ctCatch.getPosition().isValidPosition()) {
                    super.visitCtCatch(ctCatch);
                    return;
                }

                for (CtTypeReference<?> ctTypeReference : ctCatch.getParameter().getMultiTypes()) {
                    if (shouldNeverBeCaught(ctTypeReference)) {
                        addLocalProblem(
                            catchLocation(ctCatch, ctTypeReference),
                            new LocalizedMessage(
                                "exception-controlflow-should-not-be-caught",
                                Map.of("exception", ctTypeReference.getSimpleName())
                            ),
                            ProblemType.EXCEPTION_SHOULD_NEVER_BE_CAUGHT
                        );
                    }
                }

                super.visitCtCatch(ctCatch);
            }
        });
    }
}
