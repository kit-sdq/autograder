package de.firemage.autograder.core.check.comment;

import de.firemage.autograder.core.LocalizedMessage;
import de.firemage.autograder.core.ProblemType;
import de.firemage.autograder.core.check.ExecutableCheck;
import de.firemage.autograder.core.integrated.ElementUtil;
import de.firemage.autograder.core.integrated.IntegratedCheck;
import de.firemage.autograder.core.integrated.StaticAnalysis;
import spoon.reflect.code.CtCase;
import spoon.reflect.code.CtCatch;
import spoon.reflect.code.CtCatchVariable;
import spoon.reflect.code.CtConstructorCall;
import spoon.reflect.code.CtJavaDoc;
import spoon.reflect.code.CtJavaDocTag;
import spoon.reflect.code.CtThrow;
import spoon.reflect.code.CtTry;
import spoon.reflect.declaration.CtConstructor;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtExecutable;
import spoon.reflect.declaration.CtMethod;
import spoon.reflect.reference.CtTypeReference;
import spoon.reflect.visitor.CtScanner;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@ExecutableCheck(reportedProblems = {ProblemType.JAVADOC_UNDOCUMENTED_THROWS})
public class ThrowsJavadocCheck extends IntegratedCheck {
    private static boolean escapes(CtThrow statement, CtExecutable<?> executable, CtTypeReference<?> thrownType) {
        CtElement child = statement;
        for (CtElement parent : ElementUtil.parents(statement)) {
            if (parent instanceof CtExecutable<?>) {
                return parent == executable;
            }
            // A try's handlers only catch exceptions from its body, including nested blocks.
            if (parent instanceof CtTry tryStatement && child == tryStatement.getBody()
                && tryStatement.getCatchers().stream()
                    .map(CtCatch::getParameter)
                    .map(CtCatchVariable::getMultiTypes)
                    .flatMap(List::stream)
                    .anyMatch(thrownType::isSubtypeOf)) {
                return false;
            }
            child = parent;
        }
        return false;
    }

    private void checkCtExecutable(CtExecutable<?> ctExecutable) {
        Optional<CtJavaDoc> doc = ElementUtil.getJavadoc(ctExecutable);
        if (doc.isEmpty()) {
            return;
        }

        CtJavaDoc ctJavaDoc = doc.get();

        Set<String> documentedExceptions = ctJavaDoc.getTags().stream()
                .filter(tag -> (tag.getType() == CtJavaDocTag.TagType.THROWS || tag.getType() == CtJavaDocTag.TagType.EXCEPTION) && tag.getParam() != null)
                .map(CtJavaDocTag::getParam)
                .collect(Collectors.toSet());

        List<CtThrow> ctThrows = ctExecutable.filterChildren(CtThrow.class::isInstance)
                .map(CtThrow.class::cast).list();
        for (CtThrow ctThrow : ctThrows) {
            CtCase<?> ctParentCase = ctThrow.getParent(CtCase.class);
            // skip default cases in switch statements
            if (ctParentCase != null && ctParentCase.getCaseExpressions().isEmpty()) {
                continue;
            }

            if (ctThrow.getThrownExpression() instanceof CtConstructorCall<?> ctConstructorCall
                && escapes(ctThrow, ctExecutable, ctConstructorCall.getType())) {
                String name = ctConstructorCall.getType().getSimpleName();

                if (!documentedExceptions.contains(name)) {
                    addLocalProblem(
                            ctThrow,
                            new LocalizedMessage("javadoc-undocumented-throws", Map.of("exp", name)),
                            ProblemType.JAVADOC_UNDOCUMENTED_THROWS
                    );
                }
            }
        }
    }

    @Override
    protected void check(StaticAnalysis staticAnalysis) {
        staticAnalysis.getModel().getRootPackage().accept(new CtScanner() {
            @Override
            public <T> void visitCtMethod(CtMethod<T> ctMethod) {
                if (ctMethod.isPrivate() || !ctMethod.getPosition().isValidPosition()) return;

                checkCtExecutable(ctMethod);

                super.visitCtMethod(ctMethod);
            }

            @Override
            public <T> void visitCtConstructor(CtConstructor<T> ctConstructor) {
                if (ctConstructor.isPrivate() || !ctConstructor.getPosition().isValidPosition()) return;

                checkCtExecutable(ctConstructor);

                super.visitCtConstructor(ctConstructor);
            }
        });
    }
}
