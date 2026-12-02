package de.firemage.autograder.api;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Selects a type, field, or method. A null parameter list denotes a type or field.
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
