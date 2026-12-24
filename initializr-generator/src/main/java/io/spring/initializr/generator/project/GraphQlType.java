package io.spring.initializr.generator.project;

import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The types and names that a GraphQL schema can have.
 */
public final class GraphQlType {

    /**
     * The types that GraphQL does not have itself, so the project has to add them.
     */
    public static final Set<String> SCALARS = Set.of("Long", "BigInteger", "BigDecimal", "LocalDate", "LocalTime",
            "LocalDateTime", "ZonedDateTime", "Instant", "Date");

    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("java.lang.String", "String"), Map.entry("java.lang.Character", "String"),
            Map.entry("java.lang.Boolean", "Boolean"),
            Map.entry("java.lang.Integer", "Int"), Map.entry("java.lang.Short", "Int"), Map.entry("java.lang.Byte", "Int"),
            Map.entry("java.lang.Double", "Float"), Map.entry("java.lang.Float", "Float"),
            Map.entry("java.lang.Long", "Long"), Map.entry("java.math.BigInteger", "BigInteger"),
            Map.entry("java.math.BigDecimal", "BigDecimal"),
            Map.entry("java.time.LocalDate", "LocalDate"), Map.entry("java.time.LocalTime", "LocalTime"),
            Map.entry("java.time.LocalDateTime", "LocalDateTime"), Map.entry("java.time.ZonedDateTime", "ZonedDateTime"),
            Map.entry("java.time.Instant", "Instant"), Map.entry("java.util.Date", "Date"),
            Map.entry("java.util.UUID", "ID"),
            Map.entry("java.net.URL", "String"), Map.entry("java.net.URI", "String"), Map.entry("java.io.File", "String"));

    private static final Set<String> KEYS = Set.of("String", "Int", "Long", "BigInteger");

    // Those that start with two underscores belong to GraphQL
    private static final Pattern NAME = Pattern.compile("(?!__)[_A-Za-z][_0-9A-Za-z]*");

    private GraphQlType() {
    }

    /**
     * Return the GraphQL type of this Java type, or {@code null} if there is none.
     */
    public static String of(String classType) {
        return TYPES.get(classType);
    }

    /**
     * Return the GraphQL type of a primary key of this Java type.
     */
    public static String ofKey(String classType) {
        String type = of(classType);
        return KEYS.contains(type) ? "ID" : type;
    }

    public static boolean isName(String name) {
        return NAME.matcher(name).matches();
    }

}
