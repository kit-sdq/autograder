package de.firemage.autograder.core.check.general;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.MethodUtil;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import de.firemage.autograder.core.integrated.TypeUtil;
import spoon.reflect.CtModel;
import spoon.reflect.code.CtLiteral;
import spoon.reflect.code.CtTextBlock;
import spoon.reflect.declaration.CtField;
import spoon.reflect.declaration.CtMethod;
import spoon.reflect.declaration.CtModule;
import spoon.reflect.visitor.CtScanner;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Checks for magic literals in the code.
 *
 * @author Tobias Thirolf
 * @author Lucas Altenau
 */
@ExecutableCheck(reportedProblems = { ProblemType.MAGIC_LITERAL })
public class MagicLiteral extends IntegratedCheck {
    private static final Set<Double> DEFAULT_IGNORED_NUMBERS = Set.of(-1.0, 0.0, 1.0, 2.0);

    private void reportLiteral(String messageKey, CtLiteral<?> ctLiteral) {
        CtMethod<?> parentMethod = ctLiteral.getParent(CtMethod.class);
        // allow magic literals in hashCode methods (some implementations use prime numbers)
        if (parentMethod != null && TypeUtil.isTypeEqualTo(parentMethod.getType(), int.class) && parentMethod.getSimpleName().equals("hashCode")
            && MethodUtil.isOverridingMethod(parentMethod)) {
            return;
        }

        CtField<?> parent = ctLiteral.getParent(CtField.class);
        if (parent == null || !parent.isFinal()) {
            this.addLocalProblem(
                ctLiteral,
                new LocalizedMessage(
                    messageKey,
                    Map.of("value", ctLiteral.toString().replace("\n", "\\n").replace("\r", "\\r"))
                ),
                ProblemType.MAGIC_LITERAL
            );
        }
    }

    private void checkLiteral(CtLiteral<?> literal) {
        if (literal.isImplicit() || !literal.getPosition().isValidPosition() || literal.getType() == null) {
            return;
        }

        if (literal.getType().isPrimitive()) {
            if (literal.getValue() instanceof Number number && !DEFAULT_IGNORED_NUMBERS.contains(number.doubleValue())) {
                this.reportLiteral("magic-number", literal);
            } else if (literal.getValue() instanceof Character) {
                this.reportLiteral("magic-char", literal);
            }
        } else if (literal.getValue() instanceof String string && !string.isEmpty()) {
            this.reportLiteral("magic-string", literal);
        }
    }

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        CtModel submissionModel = staticAnalysis.getModel();

        for (CtModule module : submissionModel.getAllModules()) {
            module.accept(new CtScanner() {
                @Override
                public <T> void visitCtLiteral(CtLiteral<T> ctLiteral) {
                    checkLiteral(ctLiteral);
                    super.visitCtLiteral(ctLiteral);
                }

                @Override
                public void visitCtTextBlock(CtTextBlock textBlock) {
                    checkLiteral(textBlock);
                    super.visitCtTextBlock(textBlock);
                }
            });
        }
    }

    @Override
    public Optional<Integer> maximumProblems() {
        return Optional.of(1);
    }
}
