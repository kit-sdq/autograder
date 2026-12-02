package de.firemage.autograder.core.check.api;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.MethodUtil;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import de.firemage.autograder.core.integrated.UsesFinder;
import de.firemage.autograder.core.integrated.VariableUtil;
import spoon.processing.AbstractProcessor;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtFieldRead;
import spoon.reflect.code.CtInvocation;
import spoon.reflect.code.CtLiteral;
import spoon.reflect.code.CtThisAccess;
import spoon.reflect.code.CtTypeAccess;
import spoon.reflect.code.CtVariableRead;
import spoon.reflect.declaration.ModifierKind;

import java.util.Map;

@ExecutableCheck(reportedProblems = {ProblemType.SIMPLIFY_STRING_SUBSTRING})
public class SimplifyStringSubstring extends IntegratedCheck {
    // The start argument is evaluated between the two receiver reads.
    private static boolean isStable(CtExpression<?> receiver, CtExpression<?> start) {
        if (receiver == null || !receiver.getTypeCasts().isEmpty()) {
            return false;
        }

        return switch (receiver) {
            case CtFieldRead<?> read -> {
                var field = read.getVariable().getFieldDeclaration();
                yield field != null && field.hasModifier(ModifierKind.FINAL) && isStable(read.getTarget(), start);
            }
            case CtVariableRead<?> read when VariableUtil.isLocalOrParameterRead(read) -> {
                var variable = UsesFinder.getDeclaredVariable(read);
                yield variable != null && UsesFinder.variableWrites(variable).nestedIn(start).hasNone();
            }
            case CtLiteral<?> _ -> true;
            case CtThisAccess<?> _ -> true;
            case CtTypeAccess<?> _ -> true;
            default -> false;
        };
    }

    private static boolean isRedundantEnd(CtExpression<?> receiver, CtExpression<?> start, CtExpression<?> end) {
        if (receiver == null || !end.getTypeCasts().isEmpty()) {
            return false;
        }

        boolean endsAtLength = switch (end) {
            case CtInvocation<?> length -> length.getArguments().isEmpty()
                && MethodUtil.isSignatureEqualTo(length.getExecutable(), int.class, "length")
                && receiver.equals(length.getTarget());
            case CtLiteral<?> bound when bound.getValue() instanceof Integer index ->
                receiver instanceof CtLiteral<?> literal && literal.getValue() instanceof String value && index == value.length();
            default -> false;
        };
        return endsAtLength && isStable(receiver, start);
    }

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        staticAnalysis.processWith(new AbstractProcessor<CtInvocation<?>>() {
            @Override
            public void process(CtInvocation<?> invocation) {
                if (invocation.isImplicit() || !invocation.getPosition().isValidPosition()) {
                    return;
                }

                var executable = invocation.getExecutable();
                var arguments = invocation.getArguments();
                var stringType = invocation.getFactory().Type().stringType();
                if (arguments.size() != 2
                    || !stringType.equals(executable.getDeclaringType())
                    || !MethodUtil.isSignatureEqualTo(executable, String.class, "substring", int.class, int.class)) {
                    return;
                }

                CtExpression<?> receiver = invocation.getTarget();
                CtExpression<?> start = arguments.getFirst();
                if (!isRedundantEnd(receiver, start, arguments.getLast())) {
                    return;
                }

                addLocalProblem(
                    invocation,
                    new LocalizedMessage(
                        "common-reimplementation",
                        Map.of("suggestion", "%s.substring(%s)".formatted(receiver, start))
                    ),
                    ProblemType.SIMPLIFY_STRING_SUBSTRING
                );
            }
        });
    }
}
