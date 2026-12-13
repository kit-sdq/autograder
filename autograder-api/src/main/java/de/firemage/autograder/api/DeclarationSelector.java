package de.firemage.autograder.api;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Selects a declaration in the analyzed code. A selected declaration is excluded together with
 * everything nested in it (members, nested/local/anonymous classes, lambdas, statements, ...).
 *
 * <p>The syntax is similar to a javadoc {@code @link}:
 * <ul>
 *     <li>{@code Type} selects a type (class, interface, enum, record or annotation)</li>
 *     <li>{@code Type#member} selects every field or record component named {@code member}
 *     and every method named {@code member}, regardless of its parameters</li>
 *     <li>{@code Type#Type} selects every constructor of {@code Type}</li>
 *     <li>{@code Type#member(Parameter,...)} selects only the method or constructor with exactly these
 *     parameter types. {@code Type#member()} selects the one without parameters.</li>
 * </ul>
 *
 * <p>A type name without a dot is compared to the simple name, so {@code User} matches a type named
 * {@code User} in any package. A name with dots must match the end of the canonical name, for example
 * {@code Outer.Inner} or {@code com.example.Outer.Inner}.
 *
 * <p>Parameter types follow the same rules. Type arguments are not written ({@code List}, not
 * {@code List<String>}), arrays are written as {@code String[]} and varargs as {@code String...} or
 * {@code String[]}. A type variable may be written either as declared ({@code T}) or as its erasure
 * ({@code Object}, or the first bound).
 *
 * @param type the name of the type, or of the type declaring the member
 * @param member the name of the member, or {@code null} to select the type itself
 * @param parameters the parameter types, or {@code null} to select a member regardless of its parameters
 */
public record DeclarationSelector(String type, String member, List<String> parameters) {
    private static final String IDENTIFIER = "\\p{javaJavaIdentifierStart}\\p{javaJavaIdentifierPart}*";
    private static final String TYPE_NAME = IDENTIFIER + "(?:\\." + IDENTIFIER + ")*";
    private static final Pattern SELECTOR = Pattern.compile(
        "([^#()]+)(?:#([^#()]+)(?:\\(([^()]*)\\))?)?"
    );
    private static final Pattern PARAMETER = Pattern.compile(TYPE_NAME + "(?:\\[\\])*");
    private static final Pattern TYPE = Pattern.compile(TYPE_NAME);
    private static final Pattern MEMBER = Pattern.compile(IDENTIFIER);

    public DeclarationSelector {
        if (type == null || !TYPE.matcher(type).matches()) {
            throw new IllegalArgumentException("Invalid declaring type: " + type);
        }
        if ((member == null && parameters != null) || (member != null && !MEMBER.matcher(member).matches())) {
            throw new IllegalArgumentException("Invalid member name: " + member);
        }
        if (parameters != null) {
            parameters = parameters.stream().map(DeclarationSelector::normalizeParameter).toList();
        }
    }

    public static DeclarationSelector parse(String selector) {
        if (selector == null) {
            throw new IllegalArgumentException("Expected a declaration selector");
        }
        var match = SELECTOR.matcher(selector.strip());
        if (!match.matches()) {
            throw new IllegalArgumentException("Expected Type, Type#field, or Type#method(Parameter,...)");
        }

        String signature = match.group(3);
        List<String> parameters = null;
        if (signature != null) {
            parameters = signature.isBlank() ? List.of() : Arrays.stream(signature.split(",", -1))
                .map(String::strip)
                .toList();
        }
        return new DeclarationSelector(match.group(1), match.group(2), parameters);
    }

    private static String normalizeParameter(String parameter) {
        if (parameter == null) {
            throw new IllegalArgumentException("Expected a parameter type");
        }
        String normalized = parameter.endsWith("...")
            ? parameter.substring(0, parameter.length() - 3) + "[]"
            : parameter;
        if (!PARAMETER.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Invalid parameter type: " + parameter);
        }
        return normalized;
    }

    @Override
    public String toString() {
        if (this.member == null) {
            return this.type;
        }
        String target = this.type + "#" + this.member;
        return this.parameters == null ? target : target + "(" + String.join(",", this.parameters) + ")";
    }
}
