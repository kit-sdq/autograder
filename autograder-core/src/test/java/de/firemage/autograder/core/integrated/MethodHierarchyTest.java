package de.firemage.autograder.core.integrated;

import de.firemage.autograder.core.CodeModel;
import de.firemage.autograder.api.LinterException;
import de.firemage.autograder.core.file.SourceInfo;
import de.firemage.autograder.core.file.StringSourceInfo;
import de.firemage.autograder.core.file.TempLocation;
import de.firemage.autograder.core.file.UploadedFile;
import org.junit.jupiter.api.Test;
import spoon.reflect.code.CtLambda;
import spoon.reflect.declaration.CtMethod;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;


class MethodHierarchyTest {
    protected final TempLocation tempLocation;

    MethodHierarchyTest() {
        tempLocation = TempLocation.random();
    }

    @Test
    void testOverriddenMethod() throws LinterException, IOException {
        var model = buildCodeModel(StringSourceInfo.fromSourceStrings(Map.ofEntries(
                Map.entry(
                        "A",
                        """
                                public class A {
                                    public void foo() {}
                                }
                                """
                ),
                Map.entry(
                        "B",
                        """
                                public class B extends A {
                                    @Override
                                    public void foo() {}
                                }
                                """
                )
        )));

        var fooA = findMethod("foo()", "A", model);
        var fooB = findMethod("foo()", "B", model);

        assertEquals(Set.of(), MethodHierarchy.getDirectSuperMethods(fooA));
        assertEquals(Set.of(method(fooB)), MethodHierarchy.getDirectOverridingMethods(fooA));

        assertEquals(Set.of(method(fooA)), MethodHierarchy.getDirectSuperMethods(fooB));
        assertEquals(Set.of(), MethodHierarchy.getDirectOverridingMethods(fooB));
    }

    @Test
    void testPackagePrivateMethodsAcrossPackages() throws LinterException, IOException {
        var model = buildCodeModel(StringSourceInfo.fromSourceStrings(Map.of(
            "first.Base", """
                package first;
                public class Base {
                    void run() {}
                }
                """,
            "second.Middle", """
                package second;
                public class Middle extends first.Base {
                    void run() {}
                }
                """,
            "first.Leaf", """
                package first;
                public class Leaf extends second.Middle {
                    @Override
                    void run() {}

                    private final Base base = new Base() {
                        @Override
                        void run() {}
                    };
                }
                """
        )));

        var base = findMethod("run()", "first.Base", model);
        var middle = findMethod("run()", "second.Middle", model);
        var leaf = findMethod("run()", "first.Leaf", model);
        CtMethod<?> anonymous = model.getModel()
            .filterChildren(element -> element instanceof CtMethod<?> candidate
                && candidate.getDeclaringType().isAnonymous()
                && candidate.getSimpleName().equals("run"))
            .first();
        assertNotNull(anonymous);

        assertEquals(Set.of(), MethodHierarchy.getDirectSuperMethods(middle));
        assertEquals(Set.of(), MethodHierarchy.getDirectOverridingMethods(middle));
        assertEquals(Set.of(method(base)), MethodHierarchy.getDirectSuperMethods(leaf));
        assertEquals(Set.of(method(base)), MethodHierarchy.getDirectSuperMethods(anonymous));
        assertEquals(Set.of(method(leaf), method(anonymous)), MethodHierarchy.getDirectOverridingMethods(base));
    }

    @Test
    void testTripleHierarchy() throws LinterException, IOException {
        var model = buildCodeModel(StringSourceInfo.fromSourceStrings(Map.ofEntries(
                Map.entry(
                        "A",
                        """
                                public class A {
                                    public void foo() {}
                                }
                                """
                ),
                Map.entry(
                        "B",
                        """
                                public class B extends A {
                                    @Override
                                    public void foo() {}
                                }
                                """
                ),
                Map.entry(
                        "C",
                        """
                                public class C extends B {
                                    @Override
                                    public void foo() {}
                                }
                                """
                )
        )));

        var fooA = findMethod("foo()", "A", model);
        var fooB = findMethod("foo()", "B", model);
        var fooC = findMethod("foo()", "C", model);

        assertEquals(Set.of(), MethodHierarchy.getDirectSuperMethods(fooA));
        assertEquals(Set.of(method(fooB)), MethodHierarchy.getDirectOverridingMethods(fooA));

        assertEquals(Set.of(method(fooA)), MethodHierarchy.getDirectSuperMethods(fooB));
        assertEquals(Set.of(method(fooC)), MethodHierarchy.getDirectOverridingMethods(fooB));

        assertEquals(Set.of(method(fooB)), MethodHierarchy.getDirectSuperMethods(fooC));
        assertEquals(Set.of(), MethodHierarchy.getDirectOverridingMethods(fooC));
    }

    @Test
    void testIndirectOverriddenMethod() throws LinterException, IOException {
        var model = buildCodeModel(StringSourceInfo.fromSourceStrings(Map.ofEntries(
                Map.entry(
                        "A",
                        """
                                public class A {
                                    public void foo() {}
                                }
                                """
                ),
                Map.entry(
                        "B",
                        """
                                public class B extends A {}
                                """
                ),
                Map.entry(
                        "C",
                        """
                                public class C extends B {
                                    @Override
                                    public void foo() {}
                                }
                                """
                )
        )));

        var fooA = findMethod("foo()", "A", model);
        var fooC = findMethod("foo()", "C", model);

        assertEquals(Set.of(), MethodHierarchy.getDirectSuperMethods(fooA));
        assertEquals(Set.of(method(fooC)), MethodHierarchy.getDirectOverridingMethods(fooA));

        assertEquals(Set.of(method(fooA)), MethodHierarchy.getDirectSuperMethods(fooC));
        assertEquals(Set.of(), MethodHierarchy.getDirectOverridingMethods(fooC));
    }

    @Test
    void testMultipleInterface() throws LinterException, IOException {
        var model = buildCodeModel(StringSourceInfo.fromSourceStrings(Map.ofEntries(
                Map.entry(
                        "A",
                        """
                                public class A implements B, C {
                                    public void foo() {}
                                }
                                """
                ),
                Map.entry(
                        "B",
                        """
                                public interface B { void foo(); }
                                """
                ),
                Map.entry(
                        "C",
                        """
                                public interface C { void foo(); }
                                """
                )
        )));

        var fooA = findMethod("foo()", "A", model);
        var fooB = findMethod("foo()", "B", model);
        var fooC = findMethod("foo()", "C", model);

        assertEquals(Set.of(method(fooB), method(fooC)), MethodHierarchy.getDirectSuperMethods(fooA));
        assertEquals(Set.of(), MethodHierarchy.getDirectOverridingMethods(fooA));

        assertEquals(Set.of(), MethodHierarchy.getDirectSuperMethods(fooB));
        assertEquals(Set.of(method(fooA)), MethodHierarchy.getDirectOverridingMethods(fooB));

        assertEquals(Set.of(), MethodHierarchy.getDirectSuperMethods(fooC));
        assertEquals(Set.of(method(fooA)), MethodHierarchy.getDirectOverridingMethods(fooC));
    }

    @Test
    void testInterfaceHierarchy() throws LinterException, IOException {
        var model = buildCodeModel(StringSourceInfo.fromSourceStrings(Map.ofEntries(
                Map.entry(
                        "A",
                        """
                                public class A implements B {
                                    public void foo() {}
                                }
                                """
                ),
                Map.entry(
                        "B",
                        """
                                public interface B extends C { void foo(); }
                                """
                ),
                Map.entry(
                        "C",
                        """
                                public interface C { void foo(); }
                                """
                )
        )));

        var fooA = findMethod("foo()", "A", model);
        var fooB = findMethod("foo()", "B", model);
        var fooC = findMethod("foo()", "C", model);

        assertEquals(Set.of(method(fooB)), MethodHierarchy.getDirectSuperMethods(fooA));
        assertEquals(Set.of(), MethodHierarchy.getDirectOverridingMethods(fooA));

        assertEquals(Set.of(method(fooC)), MethodHierarchy.getDirectSuperMethods(fooB));
        assertEquals(Set.of(method(fooA)), MethodHierarchy.getDirectOverridingMethods(fooB));

        assertEquals(Set.of(), MethodHierarchy.getDirectSuperMethods(fooC));
        assertEquals(Set.of(method(fooB)), MethodHierarchy.getDirectOverridingMethods(fooC));
    }

    @Test
    void testInterfaceHierarchyDoubleImplement() throws LinterException, IOException {
        var model = buildCodeModel(StringSourceInfo.fromSourceStrings(Map.ofEntries(
                Map.entry(
                        "A",
                        """
                                public class A implements B, C {
                                    public void foo() {}
                                }
                                """
                ),
                Map.entry(
                        "B",
                        """
                                public interface B extends C { void foo(); }
                                """
                ),
                Map.entry(
                        "C",
                        """
                                public interface C { void foo(); }
                                """
                )
        )));

        var fooA = findMethod("foo()", "A", model);
        var fooB = findMethod("foo()", "B", model);
        var fooC = findMethod("foo()", "C", model);

        assertEquals(Set.of(method(fooB), method(fooC)), MethodHierarchy.getDirectSuperMethods(fooA));
        assertEquals(Set.of(), MethodHierarchy.getDirectOverridingMethods(fooA));

        assertEquals(Set.of(method(fooC)), MethodHierarchy.getDirectSuperMethods(fooB));
        assertEquals(Set.of(method(fooA)), MethodHierarchy.getDirectOverridingMethods(fooB));

        assertEquals(Set.of(), MethodHierarchy.getDirectSuperMethods(fooC));
        assertEquals(Set.of(method(fooA), method(fooB)), MethodHierarchy.getDirectOverridingMethods(fooC));
    }

    @Test
    void testAnonymousOverride() throws LinterException, IOException {
        var model = buildCodeModel(StringSourceInfo.fromSourceStrings(Map.ofEntries(
                Map.entry(
                        "A",
                        """
                                public class A {
                                    public void foo() {
                                        var x = new B() {
                                            public void foo(int i) {}
                                        };
                                    }
                                    
                                    public void bar(B b) {}
                                }
                                """
                ),
                Map.entry(
                        "B",
                        """
                                public interface B { void foo(int i); }
                                """
                )
        )));

        var fooB = findMethod("foo(int)", "B", model);
        var fooAnon = findMethod("foo(int)", "A$1", model);

        assertEquals(Set.of(), MethodHierarchy.getDirectSuperMethods(fooB));
        assertEquals(Set.of(method(fooAnon)), MethodHierarchy.getDirectOverridingMethods(fooB));

        assertEquals(Set.of(method(fooB)), MethodHierarchy.getDirectSuperMethods(fooAnon));
        assertEquals(Set.of(), MethodHierarchy.getDirectOverridingMethods(fooAnon));
    }

    @Test
    void testLambdaOverride() throws LinterException, IOException {
        var model = buildCodeModel(StringSourceInfo.fromSourceStrings(Map.ofEntries(
                Map.entry(
                        "A",
                        """
                                public class A {
                                    public void foo() {
                                        bar(i -> {});
                                    }
                                    
                                    public void bar(B b) {}
                                }
                                """
                ),
                Map.entry(
                        "B",
                        """
                                public interface B { void foo(int i); }
                                """
                )
        )));

        var fooB = findMethod("foo(int)", "B", model);
        var fooAnon = (CtLambda<?>) model.getModel().filterChildren(e -> e instanceof CtLambda<?>).first();

        assertEquals(Set.of(), MethodHierarchy.getDirectSuperMethods(fooB));
        assertEquals(Set.of(lambda(fooAnon)), MethodHierarchy.getDirectOverridingMethods(fooB));
    }

    private CtMethod<?> findMethod(String signature, String type, CodeModel model) {
        return model.getModel()
                .filterChildren(e -> e instanceof CtMethod<?> m
                        && m.getDeclaringType().getQualifiedName().equals(type)
                        && m.getSignature().equals(signature))
                .first();
    }

    private CodeModel buildCodeModel(SourceInfo sourceInfo) throws LinterException, IOException {
        UploadedFile file = UploadedFile.build(sourceInfo, this.tempLocation, status -> {
        }, null);
        assertNotNull(file, "Could not compile the code");
        return file.getModel();
    }

    private static MethodHierarchy.MethodOrLambda<?> method(CtMethod<?> method) {
        return new MethodHierarchy.MethodOrLambda<>(method);
    }

    private static MethodHierarchy.MethodOrLambda<?> lambda(CtLambda<?> lambda) {
        return new MethodHierarchy.MethodOrLambda<>(lambda);
    }
}
