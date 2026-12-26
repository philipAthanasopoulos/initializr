package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.GraphQlType;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.ProjectDescription;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.atteo.evo.inflector.English.plural;

/**
 * The GraphQL schema of the entities that have a GraphQL controller. The others are left out of it completely, also
 * where one of these is linked to them.
 */
class GraphQlSchema {

    private final ProjectDescription description;
    private final List<DomainClassDescription> entities;

    GraphQlSchema(ProjectDescription description) {
        this.description = description;
        this.entities = description.getDomainClassDescriptions().stream()
                .filter(DomainClassDescription::isGenerateGraphQlController).toList();
    }

    List<DomainClassDescription> getEntities() {
        return this.entities;
    }

    boolean isVersioned() {
        return this.description.getLocking() == LockingType.OPTIMISTIC;
    }

    /**
     * Return the name of the query for one record.
     */
    static String nameOf(DomainClassDescription entity) {
        return StringUtils.uncapitalize(entity.getClassName());
    }

    /**
     * Return the name of the query for all records.
     */
    String listNameOf(DomainClassDescription entity) {
        String name = plural(nameOf(entity));
        // The plural of "sheep" is no other name, and "books" can be an entity too
        boolean isTaken = this.entities.stream().anyMatch(other -> nameOf(other).equals(name));
        return isTaken ? "all" + StringUtils.capitalize(name) : name;
    }

    /**
     * Return the name of the argument for the primary key.
     */
    static String keyArgumentOf(DomainClassDescription entity) {
        String key = entity.getPrimaryKeyField().getFieldName();
        return key.equals("input") ? "id" : key;
    }

    static String keyTypeOf(DomainClassDescription entity) {
        return GraphQlType.ofKey(entity.getPrimaryKeyField().getClassType()) + "!";
    }

    Payload received(DomainClassDescription entity) {
        return Payload.received(this.description, entity);
    }

    /**
     * Return what a client can see of an entity. The controllers still return the entity itself, so that a query can
     * follow its links.
     */
    Payload returned(DomainClassDescription entity) {
        return Payload.returned(this.description, entity);
    }

    /**
     * Return the links that are saved with an entity.
     */
    List<AssociationField> linksOf(Payload payload) {
        return payload.links().stream().filter(this::isPart).toList();
    }

    private boolean isPart(AssociationField link) {
        return this.entities.stream().anyMatch(entity -> entity.getClassName().equals(link.type()));
    }

    /**
     * Return the links of an entity in both directions. A link that the DTO of its owner leaves out is not there.
     */
    private List<AssociationField> allLinksOf(DomainClassDescription entity) {
        return AssociationField.of(entity.getClassName(), this.description.getAssotiationDescriptions()).stream()
                .filter(this::isPart)
                .filter(link -> link.isOwner() ? returned(entity).links().contains(link)
                        : returned(getEntity(link.type())).links().stream().anyMatch(other -> other.name().equals(link.mappedBy())))
                .toList();
    }

    /**
     * Return whether anything besides the key is received. GraphQL has no empty inputs.
     */
    boolean hasInput(DomainClassDescription entity) {
        return !received(entity).values().isEmpty() || !linksOf(received(entity)).isEmpty();
    }

    /**
     * Return the names and types of what the mutation that creates a record takes.
     */
    Map<String, String> createArgumentsOf(DomainClassDescription entity) {
        Map<String, String> arguments = new LinkedHashMap<>(entity.isPrimaryKeyGenerated() ? Map.of() : keyArgumentsOf(entity));
        if (hasInput(entity)) {
            arguments.put("input", entity.getClassName() + "Input!");
        }
        return arguments;
    }

    Map<String, String> updateArgumentsOf(DomainClassDescription entity) {
        Map<String, String> arguments = new LinkedHashMap<>(keyArgumentsOf(entity));
        arguments.put("input", entity.getClassName() + "Input!");
        if (isVersioned()) {
            arguments.put("version", "Long");
        }
        return arguments;
    }

    static Map<String, String> keyArgumentsOf(DomainClassDescription entity) {
        return Map.of(keyArgumentOf(entity), keyTypeOf(entity));
    }

    DomainClassDescription getEntity(String className) {
        return this.entities.stream().filter(entity -> entity.getClassName().equals(className)).findFirst().orElseThrow();
    }

    /**
     * Return the types that the schema uses and GraphQL does not have itself.
     */
    Set<String> getScalars() {
        Set<String> scalars = new TreeSet<>();
        if (isVersioned()) {
            scalars.add("Long");
        }
        for (DomainClassDescription entity : this.entities) {
            Stream.concat(Stream.of(received(entity), returned(entity)).flatMap(payload -> payload.values().stream())
                            .map(field -> GraphQlType.of(field.getClassType())),
                    Stream.of(GraphQlType.ofKey(entity.getPrimaryKeyField().getClassType())))
                    .filter(GraphQlType.SCALARS::contains).forEach(scalars::add);
        }
        return scalars;
    }

    @Override
    public String toString() {
        StringBuilder schema = new StringBuilder();
        getScalars().forEach(scalar -> schema.append("scalar ").append(scalar).append("\n"));
        schema.append(schema.isEmpty() ? "" : "\n").append("type Query {\n");
        for (DomainClassDescription entity : this.entities) {
            line(schema, listNameOf(entity), Map.of(), "[" + entity.getClassName() + "!]!");
            line(schema, nameOf(entity), keyArgumentsOf(entity), entity.getClassName());
        }
        schema.append("}\n\ntype Mutation {\n");
        for (DomainClassDescription entity : this.entities) {
            writeMutations(schema, entity);
        }
        schema.append("}\n");
        for (DomainClassDescription entity : this.entities) {
            writeTypes(schema, entity);
        }
        // To link a record to one that exists, only its key is needed
        this.entities.stream().map(this::received).filter(received -> !received.isDto())
                .flatMap(received -> linksOf(received).stream()).map(AssociationField::type).distinct().forEach(type -> {
            schema.append("\ninput ").append(type).append("Key {\n");
            line(schema, getEntity(type).getPrimaryKeyField().getFieldName(), keyTypeOf(getEntity(type)));
            schema.append("}\n");
        });
        return schema.toString();
    }

    private void writeMutations(StringBuilder schema, DomainClassDescription entity) {
        String className = entity.getClassName();
        line(schema, "create" + className, createArgumentsOf(entity), className + "!");
        if (hasInput(entity)) {
            schema.append("\t\"What is left out stays the same.")
                    .append(isVersioned() ? " Nothing is updated if the version has changed since it was read." : "").append("\"\n");
            line(schema, "update" + className, updateArgumentsOf(entity), className + "!");
        }
        line(schema, "delete" + className, keyArgumentsOf(entity), "Boolean!");
    }

    private void writeTypes(StringBuilder schema, DomainClassDescription entity) {
        schema.append("\ntype ").append(entity.getClassName()).append(" {\n");
        line(schema, entity.getPrimaryKeyField().getFieldName(), keyTypeOf(entity));
        returned(entity).values().forEach(field -> line(schema, field.getFieldName(), GraphQlType.of(field.getClassType())));
        if (isVersioned()) {
            line(schema, "version", "Long");
        }
        allLinksOf(entity).forEach(link -> line(schema, link.name(), link.many() ? "[" + link.type() + "!]" : link.type()));
        schema.append("}\n");
        if (hasInput(entity)) {
            schema.append("\ninput ").append(entity.getClassName()).append("Input {\n");
            Payload received = received(entity);
            received.values().forEach(field -> line(schema, field.getFieldName(), GraphQlType.of(field.getClassType())));
            linksOf(received).forEach(link -> {
                String key = received.isDto() ? GraphQlType.ofKey(getEntity(link.type()).getPrimaryKeyField().getClassType()) : link.type() + "Key";
                line(schema, received.isDto() ? link.keyParameter() : link.name(), link.many() ? "[" + key + "!]" : key);
            });
            schema.append("}\n");
        }
    }

    private static void line(StringBuilder schema, String name, Map<String, String> arguments, String type) {
        String list = arguments.entrySet().stream().map(argument -> argument.getKey() + ": " + argument.getValue()).collect(Collectors.joining(", "));
        line(schema, list.isEmpty() ? name : name + "(" + list + ")", type);
    }

    private static void line(StringBuilder schema, String name, String type) {
        schema.append("\t").append(name).append(": ").append(type).append("\n");
    }

}
