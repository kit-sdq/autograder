package de.firemage.autograder.core.integrated.evaluator.algebra;

import de.firemage.autograder.core.integrated.ExpressionUtil;
import de.firemage.autograder.core.integrated.FactoryUtil;
import de.firemage.autograder.core.integrated.VariableUtil;
import de.firemage.autograder.core.integrated.evaluator.fold.Fold;
import spoon.reflect.code.BinaryOperatorKind;
import spoon.reflect.code.CtBinaryOperator;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtFieldRead;
import spoon.reflect.code.CtThisAccess;
import spoon.reflect.code.CtUnaryOperator;
import spoon.reflect.code.UnaryOperatorKind;
import spoon.reflect.declaration.CtField;
import spoon.reflect.declaration.ModifierKind;

/**
 * Folds {@code (a && b) || (!a && !b)} to {@code a == b}
 * and {@code (a && !b) || (!a && b)} to {@code a != b}.
 */
public final class FoldBooleanComparison implements Fold {
    private FoldBooleanComparison() {}

    public static Fold create() {
        return new FoldBooleanComparison();
    }

    @Override
    public <T> CtExpression<T> foldCtBinaryOperator(CtBinaryOperator<T> expression) {
        if (expression.getKind() != BinaryOperatorKind.OR || !expression.getTypeCasts().isEmpty()) {
            return expression;
        }

        CtBinaryOperator<?> left = getConjunction(expression.getLeftHandOperand());
        CtBinaryOperator<?> right = getConjunction(expression.getRightHandOperand());
        if (left == null || right == null) {
            return expression;
        }

        CtExpression<?> first = booleanRead(left.getLeftHandOperand());
        CtExpression<?> second = booleanRead(left.getRightHandOperand());
        if (first == null || second == null || first.equals(second)) {
            return expression;
        }

        // The second conjunction must negate both operands of the first, in either order.
        CtExpression<?> oppositeFirst = ExpressionUtil.negate(left.getLeftHandOperand());
        CtExpression<?> oppositeSecond = ExpressionUtil.negate(left.getRightHandOperand());
        if (!areOperands(right, oppositeFirst, oppositeSecond) && !areOperands(right, oppositeSecond, oppositeFirst)) {
            return expression;
        }

        boolean firstNegated = first != left.getLeftHandOperand();
        boolean secondNegated = second != left.getRightHandOperand();
        return FactoryUtil.createBinaryOperator(first, second,
            firstNegated == secondNegated ? BinaryOperatorKind.EQ : BinaryOperatorKind.NE);
    }

    private static CtBinaryOperator<?> getConjunction(CtExpression<?> expression) {
        if (expression instanceof CtBinaryOperator<?> operator
            && operator.getKind() == BinaryOperatorKind.AND
            && operator.getTypeCasts().isEmpty()) {
            return operator;
        }
        return null;
    }

    private static CtExpression<?> booleanRead(CtExpression<?> expression) {
        CtExpression<?> read = expression instanceof CtUnaryOperator<?> unary && unary.getKind() == UnaryOperatorKind.NOT
            ? unary.getOperand() : expression;
        // The replacement compares boolean values. A boxed Boolean could be compared by reference instead.
        if (!expression.getTypeCasts().isEmpty() || !read.getTypeCasts().isEmpty()
            || !read.getFactory().Type().booleanPrimitiveType().equals(read.getType())) {
            return null;
        }

        // Evaluating each input once must not remove a side effect or a volatile read.
        if (read instanceof CtFieldRead<?> field) {
            CtField<?> declaration = field.getVariable().getDeclaration();
            return field.getTarget() instanceof CtThisAccess<?> && declaration != null
                && !declaration.hasModifier(ModifierKind.VOLATILE) ? read : null;
        }
        return VariableUtil.isLocalOrParameterRead(read) ? read : null;
    }

    private static boolean areOperands(CtBinaryOperator<?> operator, CtExpression<?> left, CtExpression<?> right) {
        return left.equals(operator.getLeftHandOperand()) && right.equals(operator.getRightHandOperand());
    }
}
