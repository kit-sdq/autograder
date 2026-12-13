package de.firemage.autograder.core;

import de.firemage.autograder.api.AbstractLinter;
import de.firemage.autograder.api.CheckConfiguration;
import de.firemage.autograder.api.DeclarationSelector;
import de.firemage.autograder.api.FailureInformation;
import de.firemage.autograder.api.LinterException;
import de.firemage.autograder.core.check.AbstractCheckTest;
import de.firemage.autograder.core.file.SourceInfo;
import de.firemage.autograder.core.file.StringSourceInfo;
import de.firemage.autograder.core.file.TempLocation;
import de.firemage.autograder.core.file.UploadedFile;
import de.firemage.autograder.core.integrated.ElementUtil;
import de.firemage.autograder.core.integrated.IntegratedInCodeProblem;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import spoon.reflect.code.CtComment;
import spoon.reflect.declaration.CtClass;
import spoon.reflect.declaration.CtConstructor;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtField;
import spoon.reflect.declaration.CtMethod;
import spoon.reflect.declaration.CtNamedElement;
import spoon.reflect.declaration.CtRecord;
import spoon.reflect.declaration.CtRecordComponent;
import spoon.reflect.declaration.CtType;
import spoon.reflect.declaration.CtTypeParameter;
import spoon.reflect.visitor.filter.TypeFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class TestDeclarationExclusions {
    /**
     * Tests {@link DeclarationExclusions} directly against a fixed model.
     *
     * <p>Elements that a problem may be reported on are marked in the sources with a {@code // mark: <name>}
     * comment directly in front of them. Elements that can not carry a comment are looked up through
     * {@link #LOOKUPS} instead.
     *
     * <p>Implicit elements (the default constructor, the fields and accessors generated for a record)
     * are not tested: a problem can not be reported on them, because they have no source position.
     */
    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    class Matching {
        private static final String MARKER = "mark:";

        private static final Map<String, String> SOURCES = Map.of(
            "arbitrary.Post", """
                package arbitrary;

                import java.util.function.Supplier;

                public class Post {
                    // mark: field title
                    private String title;
                    // mark: field value
                    private int value;
                    private final Supplier<String> handler = () -> {
                        // mark: statement in lambda of field handler
                        return "";
                    };

                    static {
                        // mark: statement in static initializer
                        System.out.println("init");
                    }

                    // mark: constructor Post()
                    public Post() {
                        this("");
                    }

                    // mark: constructor Post(String)
                    public Post(String title) {
                        this.title = title;
                    }

                    public Post(int value) {
                        // mark: statement in constructor Post(int)
                        this.value = value;
                    }

                    // mark: method value()
                    public int value() {
                        return this.value;
                    }

                    // mark: method value(int)
                    public void value(int value) {
                        this.value = value;
                    }

                    public static int read() {
                        // mark: statement in method read()
                        return 1;
                    }
                }
                """,
            "other.Post", """
                package other;

                public class Post {
                    // mark: field title of other.Post
                    private String title;
                }
                """,
            "arbitrary.Outer", """
                package arbitrary;

                public class Outer {
                    public void foo() {
                        // mark: statement in Outer.foo()
                        System.out.println();
                    }

                    public static class Inner {
                        public void foo() {
                            // mark: statement in Inner.foo()
                            System.out.println();
                        }
                    }

                    public void withLocalClasses() {
                        class Local {
                            void run() {
                                // mark: statement in local class
                                System.out.println();
                            }
                        }

                        Runnable anonymous = new Runnable() {
                            @Override
                            public void run() {
                                // mark: statement in anonymous class
                                System.out.println();
                            }
                        };

                        Runnable lambda = () -> {
                            // mark: statement in lambda
                            System.out.println();
                        };
                    }
                }
                """,
            "arbitrary.Box", """
                package arbitrary;

                import java.util.List;

                public class Box<T extends Comparable<T>> {
                    // mark: method put(U)
                    public <U> void put(U value) {}
                    // mark: method bound(T)
                    public void bound(T value) {}
                    // mark: method intersection(V)
                    public <V extends Number & Comparable<V>> void intersection(V value) {}
                    // mark: method list(List<String>)
                    public void list(List<String> values) {}
                    // mark: method array(String[])
                    public void array(String[] values) {}
                    // mark: method varargs(String...)
                    public void varargs(String... values) {}
                    // mark: method matrix(int[][])
                    public void matrix(int[][] values) {}
                    // mark: method genericArray(U[])
                    public <U> void genericArray(U[] values) {}
                    // mark: method nested(Outer.Inner)
                    public void nested(Outer.Inner value) {}
                }
                """,
            "arbitrary.Point", """
                package arbitrary;

                public record Point(int x, int y) {
                    public Point {
                        // mark: statement in compact constructor
                        assert x >= 0;
                    }

                    // mark: accessor y()
                    @Override
                    public int y() {
                        return y;
                    }

                    // mark: method sum()
                    public int sum() {
                        return x + y;
                    }
                }
                """,
            "arbitrary.Color", """
                package arbitrary;

                public enum Color {
                    RED {
                        @Override
                        void paint() {
                            // mark: statement in body of RED
                            System.out.println();
                        }
                    },
                    // mark: enum constant GREEN
                    GREEN;

                    void paint() {}
                }
                """,
            "arbitrary.Shape", """
                package arbitrary;

                public interface Shape {
                    default double area() {
                        // mark: statement in default method area()
                        return 0;
                    }
                }
                """,
            "arbitrary.Marker", """
                package arbitrary;

                public @interface Marker {
                    // mark: annotation method value
                    String value();
                }
                """
        );

        private static final Map<String, Function<Matching, CtElement>> LOOKUPS = Map.of(
            "record component Point.x", test -> test.<CtRecord>type("arbitrary.Point").getRecordComponents().stream()
                .filter(component -> component.getSimpleName().equals("x"))
                .findFirst()
                .orElseThrow(),
            "type parameter T of Box", test -> test.type("arbitrary.Box").getFormalCtTypeParameters().getFirst(),
            "parameter of Post(String)", test -> test.<CtClass<?>>type("arbitrary.Post")
                .getConstructor(test.file.getModel().getFactory().Type().stringType())
                .getParameters()
                .getFirst(),
            "parameter type of Post(String)", test -> test.<CtClass<?>>type("arbitrary.Post")
                .getConstructor(test.file.getModel().getFactory().Type().stringType())
                .getParameters()
                .getFirst()
                .getType()
        );

        private UploadedFile file;

        @BeforeAll
        void buildModel() throws LinterException, IOException {
            this.file = UploadedFile.build(
                StringSourceInfo.fromSourceStrings(SOURCES), TempLocation.random(), status -> {}, null
            );
            assertNotNull(this.file, "Could not compile the code");
        }

        @AfterAll
        void closeModel() throws IOException {
            this.file.close();
        }

        @ParameterizedTest(name = "{0} excludes {1}")
        @CsvSource(delimiter = '|', textBlock = """
            # A type selector excludes everything nested in the type
            Post                         | type arbitrary.Post
            Post                         | type other.Post
            arbitrary.Post               | type arbitrary.Post
            other.Post                   | field title of other.Post
            Post                         | field title
            Post                         | statement in method read()
            Post                         | statement in static initializer
            Post                         | statement in lambda of field handler
            Post                         | parameter of Post(String)
            Post                         | parameter type of Post(String)
            Outer                        | type arbitrary.Outer$Inner
            Outer                        | statement in Inner.foo()
            Outer                        | statement in local class
            Outer                        | statement in anonymous class
            Outer                        | statement in lambda
            Inner                        | statement in Inner.foo()
            Outer.Inner                  | statement in Inner.foo()
            arbitrary.Outer.Inner        | statement in Inner.foo()
            Outer$Inner                  | statement in Inner.foo()
            arbitrary.Outer$Inner        | statement in Inner.foo()
            Outer$Inner#foo              | statement in Inner.foo()
            Point                        | statement in compact constructor
            Point                        | record component Point.x
            Color                        | statement in body of RED
            Shape                        | statement in default method area()
            Marker                       | annotation method value
            Box                          | type parameter T of Box

            # A member without parameter list selects fields and methods of that name
            Post#title                   | field title
            arbitrary.Post#title         | field title
            Post#value                   | field value
            Post#value                   | method value()
            Post#value                   | method value(int)
            Post#handler                 | statement in lambda of field handler
            Post#read                    | statement in method read()
            Outer#withLocalClasses       | statement in local class
            Outer#withLocalClasses       | statement in anonymous class
            Outer#withLocalClasses       | statement in lambda
            Inner#foo                    | statement in Inner.foo()
            Outer.Inner#foo              | statement in Inner.foo()
            Color#RED                    | statement in body of RED
            Color#GREEN                  | enum constant GREEN
            Shape#area                   | statement in default method area()
            Marker#value                 | annotation method value

            # A parameter list selects exactly one executable
            Post#value()                 | method value()
            Post#value(int)              | method value(int)
            Post#read()                  | statement in method read()
            Shape#area()                 | statement in default method area()

            # Constructors are named like their type
            Post#Post                    | constructor Post()
            Post#Post                    | constructor Post(String)
            Post#Post                    | statement in constructor Post(int)
            Post#Post()                  | constructor Post()
            Post#Post(String)            | constructor Post(String)
            Post#Post(java.lang.String)  | constructor Post(String)
            arbitrary.Post#Post(String)  | constructor Post(String)
            Post#Post(String)            | parameter of Post(String)
            Post#Post(String)            | parameter type of Post(String)
            Post#Post(int)               | statement in constructor Post(int)
            Point#Point                  | statement in compact constructor
            Point#Point(int,int)         | statement in compact constructor

            # Records
            Point#x                      | record component Point.x
            Point#y                      | accessor y()
            Point#y()                    | accessor y()
            Point#sum()                  | method sum()

            # Parameter types
            Box#put(U)                   | method put(U)
            Box#put(Object)              | method put(U)
            Box#put(java.lang.Object)    | method put(U)
            Box#bound(T)                 | method bound(T)
            Box#bound(Comparable)        | method bound(T)
            Box#intersection(V)          | method intersection(V)
            Box#intersection(Number)     | method intersection(V)
            Box#list(List)               | method list(List<String>)
            Box#list(java.util.List)     | method list(List<String>)
            Box#array(String[])          | method array(String[])
            Box#array(String...)         | method array(String[])
            Box#varargs(String...)       | method varargs(String...)
            Box#varargs(String[])        | method varargs(String...)
            Box#matrix(int[][])          | method matrix(int[][])
            Box#genericArray(U[])        | method genericArray(U[])
            Box#genericArray(Object[])   | method genericArray(U[])
            Box#nested(Inner)            | method nested(Outer.Inner)
            Box#nested(Outer.Inner)      | method nested(Outer.Inner)
            Box#nested(arbitrary.Outer.Inner) | method nested(Outer.Inner)
            Box#nested(Outer$Inner)      | method nested(Outer.Inner)
            """)
        void excludes(String selector, String target) {
            assertTrue(this.isExcluded(selector, target), () -> "%s should exclude %s".formatted(selector, target));
        }

        @ParameterizedTest(name = "{0} keeps {1}")
        @CsvSource(delimiter = '|', textBlock = """
            # Type names
            User                         | type arbitrary.Post
            other.Post                   | type arbitrary.Post
            other.Post                   | field title
            rbitrary.Post                | field title
            Inner                        | statement in Outer.foo()
            Outer.Inner                  | statement in Outer.foo()
            Outer$Inner                  | statement in Outer.foo()
            Outer#Inner                  | statement in Inner.foo()
            T                            | type parameter T of Box

            # A member selector does not select its type or its siblings
            Post#read                    | type arbitrary.Post
            Post#read                    | field title
            Post#title                   | field value
            Post#title                   | statement in method read()
            Post#Post                    | field title
            Post#Post                    | method value()
            Post#Post                    | statement in method read()
            Outer#foo                    | statement in Inner.foo()
            Outer#foo                    | statement in local class
            Inner#foo                    | statement in Outer.foo()
            Color#GREEN                  | statement in body of RED
            Color#RED                    | enum constant GREEN
            Point#y                      | record component Point.x
            Point#x                      | accessor y()
            Point#Point                  | method sum()

            # A parameter list never selects a field
            Post#title()                 | field title
            Post#value()                 | field value
            Point#x()                    | record component Point.x

            # A parameter list selects exactly one executable
            Post#value()                 | method value(int)
            Post#value(int)              | method value()
            Post#value(long)             | method value(int)
            Post#value(Integer)          | method value(int)
            Post#read(int)               | statement in method read()
            Shape#area(int)              | statement in default method area()
            Post#Post()                  | constructor Post(String)
            Post#Post(String)            | constructor Post()
            Post#Post(String)            | statement in constructor Post(int)
            Post#Post(String,int)        | constructor Post(String)
            Post#Post(Integer)           | statement in constructor Post(int)
            Post#post                    | constructor Post()

            # Parameter types
            Box#put(T)                   | method put(U)
            Box#put(String)              | method put(U)
            Box#bound(Object)            | method bound(T)
            Box#intersection(Comparable) | method intersection(V)
            Box#array(String)            | method array(String[])
            Box#matrix(int[])            | method matrix(int[][])
            Box#nested(Outer)            | method nested(Outer.Inner)
            Box#nested(other.Outer.Inner) | method nested(Outer.Inner)
            """)
        void keeps(String selector, String target) {
            assertFalse(this.isExcluded(selector, target), () -> "%s should not exclude %s".formatted(selector, target));
        }

        @ParameterizedTest(name = "a problem on {0} is excluded by {1}")
        @CsvSource(delimiter = '|', textBlock = """
            # Declarations select themselves, without package
            type arbitrary.Post                 | Post
            type other.Post                     | Post
            field title                         | Post#title
            field title of other.Post           | Post#title
            enum constant GREEN                 | Color#GREEN
            record component Point.x            | Point#x
            constructor Post()                  | Post#Post()
            constructor Post(String)            | Post#Post(String)
            method value()                      | Post#value()
            method value(int)                   | Post#value(int)
            accessor y()                        | Point#y()
            annotation method value             | Marker#value()

            # Nested types are written with their outer type
            type arbitrary.Outer$Inner          | Outer.Inner
            statement in Inner.foo()            | Outer.Inner#foo()

            # Everything else selects the closest declaration that can be named
            parameter of Post(String)           | Post#Post(String)
            parameter type of Post(String)      | Post#Post(String)
            statement in constructor Post(int)  | Post#Post(int)
            statement in method read()          | Post#read()
            statement in static initializer     | Post
            statement in lambda of field handler | Post#handler
            statement in local class            | Outer#withLocalClasses()
            statement in anonymous class        | Outer#withLocalClasses()
            statement in lambda                 | Outer#withLocalClasses()
            statement in body of RED            | Color#RED
            statement in compact constructor    | Point#Point(int,int)
            statement in default method area()  | Shape#area()
            type parameter T of Box             | Box

            # Parameter types are written as declared, without type arguments
            method put(U)                       | Box#put(U)
            method bound(T)                     | Box#bound(T)
            method intersection(V)              | Box#intersection(V)
            method list(List<String>)           | Box#list(List)
            method array(String[])              | Box#array(String[])
            method varargs(String...)           | Box#varargs(String[])
            method matrix(int[][])              | Box#matrix(int[][])
            method genericArray(U[])            | Box#genericArray(U[])
            method nested(Outer.Inner)          | Box#nested(Outer.Inner)
            """)
        void derivesSelector(String target, String expected) {
            var selector = this.problemOn(target).getDeclarationSelector();

            assertEquals(Optional.of(expected), selector.map(DeclarationSelector::toString));
        }

        /**
         * For every element a problem can be reported on, the derived selector must
         * <ul>
         *     <li>exist if the element is inside a type,</li>
         *     <li>survive a round trip through its string form,</li>
         *     <li>exclude the problem,</li>
         *     <li>and exclude no declaration except the selected one and those nested in it.</li>
         * </ul>
         */
        @Test
        void derivedSelectorsExcludeExactlyTheirDeclaration() {
            List<CtElement> declarations = new ArrayList<>();
            Set<DeclarationSelector> selectors = new LinkedHashSet<>();

            for (CtElement element : this.file.getModel().getModel().getElements(new TypeFilter<>(CtElement.class))) {
                IntegratedInCodeProblem problem;
                try {
                    problem = this.problemOn(element);
                } catch (RuntimeException e) {
                    // not every element has a position a problem could be reported on, those are irrelevant
                    continue;
                }

                if (isDeclaration(element)) {
                    declarations.add(element);
                }

                var selector = problem.getDeclarationSelector();
                if (selfAndParents(element).stream().noneMatch(Matching::isDeclaration)) {
                    assertEquals(Optional.empty(), selector, () -> "for " + element);
                    continue;
                }

                assertTrue(selector.isPresent(), () -> "No selector for " + element);
                assertEquals(selector.get(), DeclarationSelector.parse(selector.get().toString()));
                assertTrue(DeclarationExclusions.matches(problem, List.of(selector.get())),
                    () -> "%s does not exclude %s".formatted(selector.get(), element));
                selectors.add(selector.get());
            }

            for (DeclarationSelector selector : selectors) {
                for (CtElement declaration : declarations) {
                    boolean excluded = DeclarationExclusions.matches(this.problemOn(declaration), List.of(selector));
                    boolean selected = selfAndParents(declaration).stream()
                        .anyMatch(element -> DeclarationSelectors.forElement(element).equals(Optional.of(selector)));

                    if (excluded && !selected && isMethodWithSameName(declaration, selector)) {
                        // `Type#name` selects fields and methods named `name`, this is intended
                        continue;
                    }

                    assertEquals(selected, excluded, () -> "%s %s %s".formatted(
                        selector, excluded ? "should not exclude" : "should exclude", declaration
                    ));
                }
            }
        }

        private static boolean isDeclaration(CtElement element) {
            return element instanceof CtType<?> && !(element instanceof CtTypeParameter)
                || element instanceof CtField<?>
                || element instanceof CtMethod<?>
                || element instanceof CtConstructor<?>
                || element instanceof CtRecordComponent;
        }

        private static boolean isMethodWithSameName(CtElement declaration, DeclarationSelector selector) {
            return selector.member() != null && selector.parameters() == null
                && selfAndParents(declaration).stream()
                .anyMatch(element -> element instanceof CtMethod<?> method
                    && method.getSimpleName().equals(selector.member()));
        }

        private static List<CtElement> selfAndParents(CtElement element) {
            List<CtElement> result = new ArrayList<>();
            result.add(element);
            ElementUtil.parents(element).forEach(result::add);
            return result;
        }

        @Test
        void matchesIfAnySelectorMatches() {
            var problem = this.problemOn("field title");

            assertTrue(DeclarationExclusions.matches(problem, selectors("User", "Post#value", "Post#title")));
            assertFalse(DeclarationExclusions.matches(problem, selectors("User", "Post#value()")));
            assertFalse(DeclarationExclusions.matches(problem, List.of()));
        }

        @Test
        void ignoresProblemsWithoutElement() {
            var problem = new Problem(null, null, null, ProblemType.UNUSED_CODE_ELEMENT) {};

            assertFalse(DeclarationExclusions.matches(problem, selectors("Post")));
        }

        /**
         * Problems may be reported on any element. Spoon throws for some edge cases (unset parents,
         * unresolvable type parameters, ...), so check every element of the model against selectors
         * that exercise every code path.
         */
        @ParameterizedTest
        @ValueSource(strings = {
            "Post", "Outer.Inner", "Post#value", "Post#Post", "Post#Post()", "Point#x", "Box#put(U)",
            "Box#genericArray(Object[])", "Box#intersection(Number)", "Box#nested(Outer.Inner)"
        })
        void neverThrows(String selector) {
            var selectors = selectors(selector);
            for (CtElement element : this.file.getModel().getModel().getElements(new TypeFilter<>(CtElement.class))) {
                IntegratedInCodeProblem problem;
                try {
                    problem = problemOn(element);
                } catch (RuntimeException e) {
                    // not every element has a position a problem could be reported on, those are irrelevant
                    continue;
                }

                assertDoesNotThrow(() -> DeclarationExclusions.matches(problem, selectors), () -> "on " + element);
            }
        }

        private boolean isExcluded(String selector, String target) {
            return DeclarationExclusions.matches(this.problemOn(target), selectors(selector));
        }

        private IntegratedInCodeProblem problemOn(String target) {
            return this.problemOn(this.element(target));
        }

        private IntegratedInCodeProblem problemOn(CtElement element) {
            return new IntegratedInCodeProblem(
                null, element, null, ProblemType.UNUSED_CODE_ELEMENT, this.file.getSource()
            );
        }

        private CtElement element(String name) {
            var lookup = LOOKUPS.get(name);
            if (lookup != null) {
                CtElement element = lookup.apply(this);
                assertNotNull(element, "Lookup for '%s' returned null".formatted(name));
                return element;
            }

            if (name.startsWith("type ")) {
                return this.type(name.substring("type ".length()));
            }

            List<CtElement> marked = this.file.getModel().getModel()
                .getElements((CtElement element) -> element.getComments().stream()
                    .map(CtComment::getContent)
                    .map(String::strip)
                    .anyMatch((MARKER + " " + name)::equals));

            if (marked.size() != 1) {
                fail("Expected exactly one element marked with '%s %s', found %s".formatted(MARKER, name, marked));
            }

            return marked.getFirst();
        }

        @SuppressWarnings("unchecked")
        private <T extends CtType<?>> T type(String qualifiedName) {
            CtType<?> type = this.file.getModel().getFactory().Type().get(qualifiedName);
            assertNotNull(type, "No type named '%s'".formatted(qualifiedName));
            return (T) type;
        }
    }

    @Nested
    class Parsing {
        @ParameterizedTest
        @ValueSource(strings = {
            "", "#value", "Post#", "Post##value", "Post#value(", "Post#value)", "Post#value(String,)",
            "Post#value(,)", "Post#value(List<String>)", "Post#Post#Post", "Post.", ".Post", "Post..Inner",
            "Post#value.x", "1Post", "Post#1value", "Post#value(String)(int)"
        })
        void rejectsMalformedSelectors(String selector) {
            assertThrows(IllegalArgumentException.class, () -> DeclarationSelector.parse(selector));
        }

        @Test
        void rejectsNull() {
            assertThrows(IllegalArgumentException.class, () -> DeclarationSelector.parse(null));
            assertThrows(IllegalArgumentException.class, () -> new DeclarationSelector(null, null, null));
            assertThrows(IllegalArgumentException.class, () -> new DeclarationSelector("Post", null, List.of()));
            assertThrows(IllegalArgumentException.class, () -> new DeclarationSelector("Post", "value", List.of("String,")));
        }

        @Test
        void parsesSelectors() {
            assertEquals(new DeclarationSelector("Post", null, null), DeclarationSelector.parse("Post"));
            assertEquals(new DeclarationSelector("a.b.Post", null, null), DeclarationSelector.parse("a.b.Post"));
            assertEquals(new DeclarationSelector("Post", "value", null), DeclarationSelector.parse("Post#value"));
            assertEquals(new DeclarationSelector("Post", "value", List.of()), DeclarationSelector.parse("Post#value()"));
            assertEquals(
                new DeclarationSelector("Post", "value", List.of("int", "java.lang.String")),
                DeclarationSelector.parse("  Post#value( int ,  java.lang.String )  ")
            );
        }

        @Test
        void normalizesVarargsToArrays() {
            assertEquals(
                new DeclarationSelector("User", "setAccountType", List.of("AccountType[]")),
                DeclarationSelector.parse("User#setAccountType(AccountType...)")
            );
            assertEquals(
                DeclarationSelector.parse("Box#matrix(int[][])"),
                DeclarationSelector.parse("Box#matrix(int[]...)")
            );
        }

        @ParameterizedTest
        @ValueSource(strings = {"Post", "a.b.Post", "Post#value", "Post#value()", "Post#value(int,String[])"})
        void roundTripsThroughToString(String selector) {
            assertEquals(selector, DeclarationSelector.parse(selector).toString());
        }
    }

    /**
     * End-to-end test through the {@link Linter}: exclusions only apply to their own problem type,
     * and are applied before problems are limited per check.
     */
    @Nested
    class InLinter extends AbstractCheckTest {
        private static final SourceInfo SOURCE = StringSourceInfo.fromSourceStrings(Map.of(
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

        private static final CheckConfiguration CONFIG = CheckConfiguration.fromProblemTypes(
            List.of(ProblemType.USE_DIFFERENT_VISIBILITY, ProblemType.UNUSED_CODE_ELEMENT),
            Map.of(
                ProblemType.USE_DIFFERENT_VISIBILITY, selectors(
                    "User#show(AccountType[])", "User#getDisplayName()", "arbitrary.Post#MAX_POST_LENGTH",
                    "Network#isUserStorageFull()", "Network#isPostStorageFull()"
                ),
                ProblemType.UNUSED_CODE_ELEMENT, selectors("User#setDisplayName()", "User#setAccountType", "Post")
            )
        );

        @Test
        void withoutExclusions() throws LinterException, IOException {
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
            ), signatures(this.check(SOURCE, CONFIG.problemsToReport())));
        }

        @Test
        void withExclusions() throws LinterException, IOException {
            assertEquals(
                Set.of("USE_DIFFERENT_VISIBILITY:show(int)", "UNUSED_CODE_ELEMENT:keepUnused()"),
                signatures(this.checkExcluding(this.linter))
            );
        }

        @Test
        void excludesBeforeLimitingProblemsPerCheck() throws LinterException, IOException {
            var limitedLinter = new Linter(AbstractLinter.builder(Locale.US)
                .tempLocation(this.tempLocation)
                .maxProblemsPerCheck(1)
                .threads(1));

            assertEquals(
                Set.of("USE_DIFFERENT_VISIBILITY:show(int)", "UNUSED_CODE_ELEMENT:keepUnused()"),
                signatures(this.checkExcluding(limitedLinter))
            );
        }

        private List<Problem> checkExcluding(Linter linter) throws LinterException, IOException {
            try (var file = UploadedFile.build(SOURCE, this.tempLocation, status -> {}, null)) {
                return linter.checkFileFallible(file, CONFIG, status -> {}, FailureInformation.failFastConsumer());
            }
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

    private static List<DeclarationSelector> selectors(String... selectors) {
        return Arrays.stream(selectors).map(DeclarationSelector::parse).toList();
    }
}
