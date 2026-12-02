package de.firemage.autograder.core.check.api;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.integrated.FactoryUtil;
import de.firemage.autograder.core.integrated.ForLoopRange;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.MethodUtil;
import de.firemage.autograder.core.integrated.StatementUtil;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import de.firemage.autograder.core.integrated.TypeUtil;
import de.firemage.autograder.core.integrated.VariableUtil;
import spoon.processing.AbstractProcessor;
import spoon.reflect.code.BinaryOperatorKind;
import spoon.reflect.code.CtArrayAccess;
import spoon.reflect.code.CtAssignment;
import spoon.reflect.code.CtBinaryOperator;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtFieldRead;
import spoon.reflect.code.CtFor;
import spoon.reflect.code.CtInvocation;
import spoon.reflect.code.CtLiteral;
import spoon.reflect.code.CtLocalVariable;
import spoon.reflect.code.CtNewArray;
import spoon.reflect.code.CtOperatorAssignment;
import spoon.reflect.code.CtStatement;
import spoon.reflect.code.CtVariableRead;
import spoon.reflect.code.UnaryOperatorKind;
import spoon.reflect.factory.Factory;
import spoon.reflect.reference.CtLocalVariableReference;
import spoon.reflect.reference.CtParameterReference;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@ExecutableCheck(reportedProblems = {ProblemType.COMMON_REIMPLEMENTATION_ARRAY_COPY})
public class UseArrayCopy extends IntegratedCheck {
    private static boolean isLoopIndex(CtExpression<?> expression, ForLoopRange range) {
        return expression instanceof CtVariableRead<?> read
            && read.getTypeCasts().isEmpty()
            && range.loopVariable().equals(read.getVariable());
    }

    private static boolean isLocalOrParameterRead(CtExpression<?> expression) {
        return expression instanceof CtVariableRead<?> read
            && read.getTypeCasts().isEmpty()
            && (read.getVariable() instanceof CtLocalVariableReference<?> || read.getVariable() instanceof CtParameterReference<?>);
    }

    private static boolean isStableTerm(CtExpression<?> expression) {
        if (isLocalOrParameterRead(expression)) {
            return true;
        }
        if (expression instanceof CtFieldRead<?> read) {
            return read.getVariable().getSimpleName().equals("length")
                && isLocalOrParameterRead(read.getTarget())
                && read.getTarget().getType() != null
                && read.getTarget().getType().isArray();
        }
        return expression instanceof CtInvocation<?> invocation
            && isLocalOrParameterRead(invocation.getTarget())
            && invocation.getTarget().getType() != null
            && TypeUtil.isTypeEqualTo(invocation.getTarget().getType(), String.class)
            && MethodUtil.isSignatureEqualTo(invocation.getExecutable(), int.class, "length");
    }

    private record Term(CtExpression<?> expression, boolean positive) {}

    private static final class AdditiveTerms {
        private final List<Term> terms = new ArrayList<>();
        private int constant;

        private boolean add(CtExpression<?> expression, boolean positive) {
            if (!expression.getTypeCasts().isEmpty()) {
                return false;
            }
            if (expression instanceof CtBinaryOperator<?> operator
                && (operator.getKind() == BinaryOperatorKind.PLUS || operator.getKind() == BinaryOperatorKind.MINUS)
                && operator.getType() != null
                && TypeUtil.isTypeEqualTo(operator.getType(), int.class)) {
                return this.add(operator.getLeftHandOperand(), positive)
                    && this.add(operator.getRightHandOperand(), positive == (operator.getKind() == BinaryOperatorKind.PLUS));
            }
            if (expression instanceof CtLiteral<?> literal && literal.getValue() instanceof Integer value) {
                this.constant += positive ? value : -value;
                return true;
            }
            if (!isStableTerm(expression)) {
                return false;
            }
            if (!this.terms.remove(new Term(expression, !positive))) {
                this.terms.add(new Term(expression, positive));
            }
            return true;
        }

        private CtExpression<?> toExpression(Factory factory) {
            CtExpression<?> result = null;
            for (Term term : this.terms) {
                if (result == null) {
                    result = term.positive() ? term.expression()
                        : FactoryUtil.createUnaryOperator(UnaryOperatorKind.NEG, term.expression());
                } else {
                    result = FactoryUtil.createBinaryOperator(
                        result, term.expression(), term.positive() ? BinaryOperatorKind.PLUS : BinaryOperatorKind.MINUS
                    );
                }
            }
            if (result == null) {
                return factory.createLiteral(this.constant);
            }
            if (this.constant < 0 && this.constant != Integer.MIN_VALUE) {
                return FactoryUtil.createBinaryOperator(result, factory.createLiteral(-this.constant), BinaryOperatorKind.MINUS);
            }
            if (this.constant != 0) {
                return FactoryUtil.createBinaryOperator(result, factory.createLiteral(this.constant), BinaryOperatorKind.PLUS);
            }
            return result;
        }
    }

    private static CtExpression<?> firstIndex(CtExpression<?> index, ForLoopRange range) {
        if (isLoopIndex(index, range)) {
            return range.start();
        }

        AdditiveTerms sum = new AdditiveTerms();
        if (!sum.add(range.start(), true) || !sum.add(index, true)) {
            return null;
        }
        // An array index must increase by exactly one for every loop iteration.
        List<Term> loopTerms = sum.terms.stream().filter(term -> isLoopIndex(term.expression(), range)).toList();
        if (loopTerms.size() != 1 || !loopTerms.get(0).positive()) {
            return null;
        }
        sum.terms.remove(loopTerms.get(0));
        return sum.toExpression(index.getFactory());
    }

    private static boolean hasCompatibleComponentTypes(CtArrayAccess<?, ?> source, CtArrayAccess<?, ?> destination) {
        var sourceType = source.getType();
        var destinationType = destination.getType();
        return sourceType != null && destinationType != null
            && (sourceType.equals(destinationType) || (!sourceType.isPrimitive() && !destinationType.isPrimitive()));
    }

    private static boolean isAllocatedAfter(CtVariableRead<?> array, CtVariableRead<?> other) {
        var otherVariable = other.getVariable().getDeclaration();
        return array.getVariable().getDeclaration() instanceof CtLocalVariable<?> local
            && local.getPosition().isValidPosition()
            && otherVariable != null && otherVariable.getPosition().isValidPosition()
            && local.getPosition().getSourceStart() > otherVariable.getPosition().getSourceStart()
            && VariableUtil.getEffectivelyFinalExpression(local).orElse(null) instanceof CtNewArray<?>
            && VariableUtil.isEffectivelyFinal(otherVariable);
    }

    private void checkArrayCopy(CtFor ctFor) {
        ForLoopRange range = ForLoopRange.fromCtFor(ctFor).orElse(null);
        List<CtStatement> statements = StatementUtil.getEffectiveStatements(ctFor.getBody());
        if (statements.size() != 1 || range == null
            || !(statements.get(0) instanceof CtAssignment<?, ?> assignment)
            || assignment instanceof CtOperatorAssignment<?, ?>
            || !(assignment.getAssigned() instanceof CtArrayAccess<?, ?> destination)
            || !(assignment.getAssignment() instanceof CtArrayAccess<?, ?> source)
            || destination.getTarget() == null || source.getTarget() == null
            || !source.getTypeCasts().isEmpty()
            || !hasCompatibleComponentTypes(source, destination)) {
            return;
        }

        CtExpression<?> sourceStart = firstIndex(source.getIndexExpression(), range);
        CtExpression<?> destinationStart = firstIndex(destination.getIndexExpression(), range);
        if (sourceStart == null || destinationStart == null) {
            return;
        }

        CtExpression<?> length = range.length();
        if (!isLoopIndex(destination.getIndexExpression(), range) || !isLoopIndex(source.getIndexExpression(), range)) {
            AdditiveTerms difference = new AdditiveTerms();
            if (!(destination.getTarget() instanceof CtVariableRead<?> destinationArray)
                || !(source.getTarget() instanceof CtVariableRead<?> sourceArray)
                || !isLocalOrParameterRead(destinationArray) || !isLocalOrParameterRead(sourceArray)
                || !difference.add(range.end(), true) || !difference.add(range.start(), false)
                || difference.terms.stream().anyMatch(term -> isLoopIndex(term.expression(), range))) {
                return;
            }
            // A forward loop can read its own writes when the arrays alias and the indices differ.
            if (!sourceStart.equals(destinationStart)
                && !isAllocatedAfter(destinationArray, sourceArray)
                && !isAllocatedAfter(sourceArray, destinationArray)) {
                return;
            }
            length = difference.toExpression(ctFor.getFactory());
        }

        this.addLocalProblem(
            ctFor,
            new LocalizedMessage(
                "common-reimplementation",
                Map.of(
                    "suggestion", "System.arraycopy(%s, %s, %s, %s, %s)".formatted(
                        source.getTarget(), sourceStart, destination.getTarget(), destinationStart, length
                    )
                )
            ),
            ProblemType.COMMON_REIMPLEMENTATION_ARRAY_COPY
        );
    }

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        staticAnalysis.processWith(new AbstractProcessor<CtFor>() {
            @Override
            public void process(CtFor ctFor) {
                if (ctFor.isImplicit() || !ctFor.getPosition().isValidPosition()) {
                    return;
                }

                checkArrayCopy(ctFor);
            }
        });
    }
}
