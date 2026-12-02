package de.firemage.autograder.core;

import de.firemage.autograder.api.AbstractLinter;
import de.firemage.autograder.api.CheckConfiguration;
import de.firemage.autograder.api.DeclarationSelector;
import de.firemage.autograder.api.FailureInformation;
import de.firemage.autograder.core.check.AbstractCheckTest;
import de.firemage.autograder.core.file.StringSourceInfo;
import de.firemage.autograder.core.file.UploadedFile;
import de.firemage.autograder.core.integrated.IntegratedInCodeProblem;
import org.junit.jupiter.api.Test;
import spoon.reflect.declaration.CtMethod;
import spoon.reflect.declaration.CtNamedElement;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestDeclarationExclusions extends AbstractCheckTest {
    @Test
    void filtersDeclarationsFromBothChecks() throws Exception {
        var source = StringSourceInfo.fromSourceStrings(Map.of(
            "arbitrary.User", """
                package arbitrary;
                public class User {
                    public static void main(String[] args) {
                        show(new AccountType[0]);
                        show(1);
                        System.out.println(Post.read());
                        System.out.println(new Network().size());
                        System.out.println(new User().getDisplayName());
                    }
                    public static void show(AccountType... accounts) { System.out.println(accounts.length); }
                    public static void show(int count) { System.out.println(count); }
                    public String getDisplayName() { return ""; }
                    public void setDisplayName() {}
                    public void setAccountType() {}
                    public void keepUnused() {}
                }
                class AccountType {}
                """,
            "arbitrary.Post", """
                package arbitrary;
                public class Post {
                    public static final int MAX_POST_LENGTH = 100;
                    public static int read() { return MAX_POST_LENGTH; }
                    public String getText() { return ""; }
                }
                """,
            "arbitrary.Network", """
                package arbitrary;
                public class Network {
                    public boolean isUserStorageFull() { return true; }
                    public boolean isPostStorageFull() { return true; }
                    public boolean size() { return isUserStorageFull() && isPostStorageFull(); }
                }
                """
        ));
        var config = CheckConfiguration.fromProblemTypes(
            List.of(ProblemType.USE_DIFFERENT_VISIBILITY, ProblemType.UNUSED_CODE_ELEMENT),
            Map.of(
                ProblemType.USE_DIFFERENT_VISIBILITY, selectors(
                    "User#show(AccountType[])", "User#getDisplayName()", "arbitrary.Post#MAX_POST_LENGTH",
                    "Network#isUserStorageFull()", "Network#isPostStorageFull()"
                ),
                ProblemType.UNUSED_CODE_ELEMENT, selectors("User#setDisplayName()", "User#setAccountType()", "Post")
            )
        );

        var baseline = signatures(this.check(source, config.problemsToReport()));
        assertEquals(Set.of(
            "USE_DIFFERENT_VISIBILITY:show(arbitrary.AccountType[])",
            "USE_DIFFERENT_VISIBILITY:show(int)",
            "USE_DIFFERENT_VISIBILITY:MAX_POST_LENGTH",
            "USE_DIFFERENT_VISIBILITY:getDisplayName()",
            "USE_DIFFERENT_VISIBILITY:isUserStorageFull()",
            "USE_DIFFERENT_VISIBILITY:isPostStorageFull()",
            "UNUSED_CODE_ELEMENT:setDisplayName()",
            "UNUSED_CODE_ELEMENT:setAccountType()",
            "UNUSED_CODE_ELEMENT:keepUnused()",
            "UNUSED_CODE_ELEMENT:getText()"
        ), baseline);

        var expected = Set.of("USE_DIFFERENT_VISIBILITY:show(int)", "UNUSED_CODE_ELEMENT:keepUnused()");
        try (var file = UploadedFile.build(source, this.tempLocation, status -> {}, null)) {
            var actual = this.linter.checkFileFallible(file, config, status -> {}, FailureInformation.failFastConsumer());
            assertEquals(expected, signatures(actual));
        }

        var limitedLinter = new Linter(AbstractLinter.builder(Locale.US)
            .tempLocation(this.tempLocation)
            .maxProblemsPerCheck(1)
            .threads(1));
        try (var file = UploadedFile.build(source, this.tempLocation, status -> {}, null)) {
            var actual = limitedLinter.checkFileFallible(file, config, status -> {}, FailureInformation.failFastConsumer());
            assertEquals(expected, signatures(actual));
        }
    }

    private static List<DeclarationSelector> selectors(String... selectors) {
        return java.util.Arrays.stream(selectors).map(DeclarationSelector::parse).toList();
    }

    @Test
    void rejectsMalformedSelectors() {
        assertThrows(IllegalArgumentException.class, () -> DeclarationSelector.parse("User#"));
        assertThrows(IllegalArgumentException.class, () -> new DeclarationSelector("User", "setAccountType", List.of("AccountType,")));
        assertEquals(new DeclarationSelector("User", "setAccountType", List.of("AccountType[]")),
            DeclarationSelector.parse("User#setAccountType(AccountType...)"));
    }

    private static Set<String> signatures(List<Problem> problems) {
        return problems.stream().map(problem -> {
            var element = ((IntegratedInCodeProblem) problem).getElement();
            String name = element instanceof CtMethod<?> method
                ? method.getSignature()
                : ((CtNamedElement) element).getSimpleName();
            return problem.getProblemType() + ":" + name;
        }).collect(Collectors.toSet());
    }
}
