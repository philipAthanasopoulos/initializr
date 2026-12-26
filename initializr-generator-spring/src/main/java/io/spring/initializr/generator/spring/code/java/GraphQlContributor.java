package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.SourceStructure;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.contributor.ProjectContributor;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Writes what the GraphQL controllers need: the schema, the types that GraphQL does not have itself, and the errors.
 * Next to it, it writes what a front end with Apollo Client needs.
 */
class GraphQlContributor implements ProjectContributor {

    private static final String SCALARS = """
            package %s;

            import graphql.GraphQLContext;
            import graphql.execution.CoercedVariables;
            import graphql.language.AstPrinter;
            import graphql.language.Value;
            import graphql.schema.Coercing;
            import graphql.schema.CoercingParseLiteralException;
            import graphql.schema.CoercingParseValueException;
            import graphql.schema.GraphQLScalarType;
            %s
            import org.springframework.context.annotation.Bean;
            import org.springframework.context.annotation.Configuration;
            import org.springframework.graphql.execution.RuntimeWiringConfigurer;

            /**
             * The types in the schema that GraphQL does not have itself. Numbers stay numbers, the others are text.
             */
            @Configuration
            public class GraphQlScalars {

                @Bean
                public RuntimeWiringConfigurer scalars() {
                    return (wiring) -> wiring
            %s;
                }

                private static GraphQLScalarType scalar(String name, Function<String, Object> reader) {
                    return GraphQLScalarType.newScalar().name(name).coercing(new Coercing<Object, Object>() {

                        @Override
                        public Object serialize(Object value, GraphQLContext context, Locale locale) {
            %s                return (value instanceof Number) ? value : value.toString();
                        }

                        @Override
                        public Object parseValue(Object input, GraphQLContext context, Locale locale) {
                            try {
                                return reader.apply(input.toString());
                            }
                            catch (RuntimeException ex) {
                                throw new CoercingParseValueException("'" + input + "' is not a valid " + name, ex);
                            }
                        }

                        @Override
                        public Object parseLiteral(Value<?> input, CoercedVariables variables, GraphQLContext context,
                                Locale locale) {
                            String text = AstPrinter.printAst(input).replace("\\"", "");
                            try {
                                return reader.apply(text);
                            }
                            catch (RuntimeException ex) {
                                throw new CoercingParseLiteralException("'" + text + "' is not a valid " + name, ex);
                            }
                        }

                    }).build();
                }

            }
            """;

    private static final Map<String, String> IMPORTS = Map.of("BigDecimal", "java.math.BigDecimal", "BigInteger", "java.math.BigInteger",
            "LocalDate", "java.time.LocalDate", "LocalTime", "java.time.LocalTime", "LocalDateTime", "java.time.LocalDateTime",
            "ZonedDateTime", "java.time.ZonedDateTime", "Instant", "java.time.Instant", "Date", "java.util.Date");

    private static final Map<String, String> READERS = Map.of("Long", "Long::valueOf", "BigDecimal", "BigDecimal::new",
            "BigInteger", "BigInteger::new", "Date", "(text) -> Date.from(Instant.parse(text))");

    // What these two write themselves can't be read by JavaScript
    private static final Map<String, String> WRITERS = Map.of(
            "Date", writer("Date date", "date.toInstant()"),
            "ZonedDateTime", writer("ZonedDateTime time", "time.toOffsetDateTime()"));

    private static final String ERRORS = """
            package %s;

            import graphql.GraphQLError;
            import graphql.GraphqlErrorBuilder;
            import java.util.Map;
            import java.util.Objects;
            import java.util.stream.Collectors;
            import org.springframework.graphql.data.method.annotation.GraphQlExceptionHandler;
            import org.springframework.graphql.execution.ErrorType;
            import org.springframework.http.HttpStatus;
            import org.springframework.validation.BindException;
            import org.springframework.web.bind.annotation.ControllerAdvice;
            import org.springframework.web.server.ResponseStatusException;

            /**
             * Tells what went wrong. GraphQL always answers with a 200, so the status is in the error.
             */
            @ControllerAdvice
            public class GraphQlErrors {

                @GraphQlExceptionHandler
                public GraphQLError handle(ResponseStatusException ex, GraphqlErrorBuilder<?> error) {
                    boolean isMissing = HttpStatus.NOT_FOUND.equals(ex.getStatusCode());
                    return error.errorType(isMissing ? ErrorType.NOT_FOUND : ErrorType.BAD_REQUEST)
                        .message(Objects.requireNonNullElse(ex.getReason(), isMissing ? "Not found" : ex.getMessage()))
                        .extensions(Map.of("status", ex.getStatusCode().value()))
                        .build();
                }

                // For values that the schema allows, but the type of the field does not
                @GraphQlExceptionHandler
                public GraphQLError handle(BindException ex, GraphqlErrorBuilder<?> error) {
                    String values = ex.getFieldErrors()
                        .stream()
                        .map((fieldError) -> String.valueOf(fieldError.getRejectedValue()))
                        .collect(Collectors.joining(", "));
                    return error.errorType(ErrorType.BAD_REQUEST)
                        .message("Not a valid value: " + values)
                        .extensions(Map.of("status", HttpStatus.BAD_REQUEST.value()))
                        .build();
                }

            }
            """;

    private static final String CLIENT = """
            import { ApolloClient, HttpLink, InMemoryCache } from '@apollo/client'

            export const client = new ApolloClient({
              link: new HttpLink({ uri: 'http://localhost:8000/graphql' }),
              cache: new InMemoryCache(%s),
            })
            """;

    private static final String OPERATION = """

            export const %s = gql`
              %s {
                  ...%sFields
                }
              }
              ${%s_FIELDS}
            `
            """;

    private final ProjectDescription description;
    private final GraphQlSchema schema;

    GraphQlContributor(ProjectDescription description) {
        this.description = description;
        this.schema = new GraphQlSchema(description);
    }

    @Override
    public void contribute(Path projectRoot) throws IOException {
        SourceStructure source = this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage());
        Files.writeString(source.createResourceFile("graphql", "schema.graphqls"), this.schema.toString());
        String config = this.description.getPackageName() + ".config";
        // It is for the controllers of all entities, so it does not belong to one of them
        String errors = Layer.isByEntity(this.description) ? config : this.description.getPackageName() + ".controllers.graphql";
        Files.writeString(source.createSourceFile(errors, "GraphQlErrors"), ERRORS.formatted(errors));
        if (!this.schema.getScalars().isEmpty()) {
            Files.writeString(source.createSourceFile(config, "GraphQlScalars"), writeScalars(config));
        }

        Path directory = Files.createDirectories(projectRoot.resolve("apollo-client"));
        // Not client.js, because "Client" is a common entity
        Files.writeString(directory.resolve("apolloClient.js"), writeClient());
        for (DomainClassDescription entity : this.schema.getEntities()) {
            Files.writeString(directory.resolve(GraphQlSchema.nameOf(entity) + ".js"), writeOperations(entity));
        }
    }

    private String writeScalars(String packageName) {
        Set<String> scalars = this.schema.getScalars();
        Set<String> imports = new TreeSet<>(Set.of("java.util.Locale", "java.util.function.Function"));
        scalars.stream().filter(IMPORTS::containsKey).map(IMPORTS::get).forEach(imports::add);
        if (scalars.contains("Date")) {
            imports.add(IMPORTS.get("Instant"));
        }
        return SCALARS.formatted(packageName,
                imports.stream().map(name -> "import " + name + ";").collect(Collectors.joining("\n")),
                scalars.stream().map(name -> "            .scalar(scalar(\"" + name + "\", " + READERS.getOrDefault(name, name + "::parse") + "))")
                        .collect(Collectors.joining("\n")),
                scalars.stream().map(name -> WRITERS.getOrDefault(name, "")).collect(Collectors.joining()));
    }

    private String writeClient() {
        // Apollo Client finds a record in its cache by "id", unless it is told otherwise
        String keys = this.schema.getEntities().stream()
                .filter(entity -> !entity.getPrimaryKeyField().getFieldName().equals("id"))
                .map(entity -> "      " + entity.getClassName() + ": { keyFields: ['" + entity.getPrimaryKeyField().getFieldName() + "'] },\n")
                .collect(Collectors.joining());
        return CLIENT.formatted(keys.isEmpty() ? "" : "{\n    typePolicies: {\n" + keys + "    },\n  }");
    }

    private String writeOperations(DomainClassDescription entity) {
        String className = entity.getClassName();
        String listName = this.schema.listNameOf(entity);

        StringBuilder code = new StringBuilder("import { gql } from '@apollo/client'\n\nexport const ")
                .append(toConstant(className)).append("_FIELDS = gql`\n  fragment ").append(className).append("Fields on ").append(className).append(" {\n    ")
                .append(entity.getPrimaryKeyField().getFieldName()).append("\n");
        for (FieldDescription field : this.schema.returned(entity).values()) {
            code.append("    ").append(field.getFieldName()).append("\n");
        }
        if (this.schema.isVersioned()) {
            code.append("    version\n");
        }
        for (AssociationField link : this.schema.linksOf(this.schema.returned(entity))) {
            code.append("    ").append(link.name()).append(" {\n      ")
                    .append(this.schema.getEntity(link.type()).getPrimaryKeyField().getFieldName()).append("\n    }\n");
        }
        code.append("  }\n`\n");

        code.append(writeOperation("query", "get" + StringUtils.capitalize(listName), listName, Map.of(), entity));
        code.append(writeOperation("query", "get" + className, GraphQlSchema.nameOf(entity), GraphQlSchema.keyArgumentsOf(entity), entity));
        code.append(writeOperation("mutation", "create" + className, "create" + className, this.schema.createArgumentsOf(entity), entity));
        if (this.schema.hasInput(entity)) {
            code.append(writeOperation("mutation", "update" + className, "update" + className, this.schema.updateArgumentsOf(entity), entity));
        }
        String delete = "delete" + className;
        return code.append("\nexport const ").append(toConstant(delete)).append(" = gql`\n  ")
                .append(writeCall("mutation", delete, delete, GraphQlSchema.keyArgumentsOf(entity))).append("\n  }\n`\n").toString();
    }

    private static String writer(String type, String value) {
        return ("if (value instanceof " + type + ") {\n    return " + value + ".toString();\n}\n").indent(16);
    }

    private static String writeOperation(String kind, String name, String field, Map<String, String> arguments, DomainClassDescription entity) {
        return OPERATION.formatted(toConstant(name), writeCall(kind, name, field, arguments), entity.getClassName(), toConstant(entity.getClassName()));
    }

    private static String writeCall(String kind, String name, String field, Map<String, String> arguments) {
        String variables = arguments.entrySet().stream().map(argument -> "$" + argument.getKey() + ": " + argument.getValue()).collect(Collectors.joining(", "));
        String values = arguments.keySet().stream().map(argument -> argument + ": $" + argument).collect(Collectors.joining(", "));
        return kind + " " + StringUtils.capitalize(name) + (arguments.isEmpty() ? "" : "(" + variables + ")") + " {\n    "
                + field + (arguments.isEmpty() ? "" : "(" + values + ")");
    }

    static String toConstant(String name) {
        return AssociationField.separate(name, "_").toUpperCase();
    }

}
