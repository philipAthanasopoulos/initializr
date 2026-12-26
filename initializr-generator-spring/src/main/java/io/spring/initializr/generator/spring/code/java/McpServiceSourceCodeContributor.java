package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.*;
import io.spring.initializr.generator.language.java.JavaCompilationUnit;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.McpOperation;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.contributor.ProjectContributor;
import io.spring.initializr.generator.version.Version;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static java.lang.reflect.Modifier.*;
import static org.atteo.evo.inflector.English.plural;

/**
 * Writes the tools that let an assistant work with the entities.
 */
public class McpServiceSourceCodeContributor<T extends TypeDeclaration, C extends CompilationUnit<T>, S extends SourceCode<T, C>> implements ProjectContributor {
    private final List<DomainClassDescription> domainClassDescriptions;
    private final SourceCodeWriter<S> sourceCodeWriter;
    private final Supplier<S> sourceFactory;
    private final ProjectDescription description;
    private final String annotations;

    public McpServiceSourceCodeContributor(SourceCodeWriter<S> sourceCodeWriter, Supplier<S> sourceFactory, ProjectDescription description) {
        this.sourceCodeWriter = sourceCodeWriter;
        this.sourceFactory = sourceFactory;
        this.description = description;
        this.domainClassDescriptions = description.getDomainClassDescriptions();
        // Spring AI took them over in 2.0, for Spring Boot 4
        this.annotations = description.getPlatformVersion() != null && description.getPlatformVersion().compareTo(Version.parse("4.0.0-M1")) < 0
                ? "org.springaicommunity.mcp.annotation." : "org.springframework.ai.mcp.annotation.";
    }


    @Override
    public void contribute(Path projectRoot) throws IOException {
        S sourceCode = this.sourceFactory.get();

        for (DomainClassDescription domainClassDescription : domainClassDescriptions) {
            Set<McpOperation> operations = domainClassDescription.getMcpOperations();
            // Only an entity with a controller has the code that the tools use
            if (operations.isEmpty() || !domainClassDescription.hasController()) {
                continue;
            }
            String className = domainClassDescription.getClassName();
            JavaCompilationUnit mcpServiceCompilationUnit = (JavaCompilationUnit) sourceCode.
                    createCompilationUnit(Layer.MCP_SERVICE.packageOf(this.description, className), className + "McpService");
            JavaTypeDeclaration mcpServiceTypeDeclaration = mcpServiceCompilationUnit.createTypeDeclaration(className + "McpService");
            mcpServiceTypeDeclaration.modifiers(PUBLIC);
            mcpServiceTypeDeclaration.annotations().add(ClassName.of("org.springframework.stereotype.Component"));

            boolean saves = operations.contains(McpOperation.CREATE) || operations.contains(McpOperation.UPDATE);
            EntityAccess access = EntityAccess.of(this.description, domainClassDescription);
            access.addFields(mcpServiceTypeDeclaration, saves, operations.contains(McpOperation.DELETE));
            if (operations.contains(McpOperation.GET_ALL)) {
                addFindAllMethod(domainClassDescription, access, mcpServiceTypeDeclaration);
            }
            if (operations.contains(McpOperation.GET_BY_ID)) {
                addGetEntityByIdMethod(domainClassDescription, access, mcpServiceTypeDeclaration);
            }
            if (operations.contains(McpOperation.CREATE)) {
                addCreateEntityMethod(domainClassDescription, access, mcpServiceTypeDeclaration);
            }
            if (operations.contains(McpOperation.UPDATE)) {
                addUpdateEntityMethod(domainClassDescription, access, mcpServiceTypeDeclaration);
            }
            if (operations.contains(McpOperation.DELETE)) {
                addDeleteEntityByIdMethod(domainClassDescription, access, mcpServiceTypeDeclaration);
            }
            if (saves) {
                if (!received(domainClassDescription).isDto()) {
                    addToEntityMethod(domainClassDescription, mcpServiceTypeDeclaration);
                }
                access.addHelpers(mcpServiceTypeDeclaration);
            }
        }

        this.sourceCodeWriter.writeTo(
                this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage()),
                sourceCode);
    }

    private void addFindAllMethod(DomainClassDescription entity, EntityAccess access, JavaTypeDeclaration type) {
        String className = entity.getClassName();
        addTool(type, "get-" + separate(plural(className), "-"), "Returns all " + separate(plural(className), " "), true, false, access,
                JavaMethodDeclaration.method("getAll" + plural(className))
                        .modifiers(PUBLIC)
                        .returning("java.util.List")
                        .returnGenerics(returned(entity).type())
                        .body(EntityAccess.returning(returned(entity).fromAll(access.findAll()))));
    }

    private void addGetEntityByIdMethod(DomainClassDescription entity, EntityAccess access, JavaTypeDeclaration type) {
        String className = entity.getClassName();
        addTool(type, "get-" + separate(className, "-") + "-by-id", "Returns the " + words(className) + " with this " + words(keyOf(entity)), true, false, access,
                JavaMethodDeclaration.method("get" + className + "ById")
                        .modifiers(PUBLIC)
                        .returning(returned(entity).type())
                        .parameters(keyParameter(entity, "The " + words(keyOf(entity)) + " of the " + words(entity.getClassName())))
                        .body(returned(entity).returnFrom(access.find(keyOf(entity)))));
    }

    private void addCreateEntityMethod(DomainClassDescription entity, EntityAccess access, JavaTypeDeclaration type) {
        String className = entity.getClassName();
        List<Parameter> parameters = new ArrayList<>();
        CodeBlock.Builder code = CodeBlock.builder();
        String key = keyOf(entity);
        boolean hasKey = !entity.isPrimaryKeyGenerated();
        if (hasKey) {
            parameters.add(keyParameter(entity, "The " + words(key) + " of the new " + words(className)));
        }
        parameters.addAll(valueParameters(entity, true));
        CodeBlock record = toRecord(entity, access, "new", hasKey, parameters, code);
        if (hasKey && !received(entity).isDto()) {
            code.addStatement("$L.set$L($L)", record, StringUtils.capitalize(key), key);
        }
        code.add(access.save(record, returned(entity)::returnFrom));
        addTool(type, "create-" + separate(className, "-"), "Creates a new " + words(className) + " and returns it", false, false, access,
                JavaMethodDeclaration.method("create" + className)
                        .modifiers(PUBLIC)
                        .returning(returned(entity).type())
                        .parameters(parameters.toArray(Parameter[]::new))
                        .body(code.build()));
    }

    private void addUpdateEntityMethod(DomainClassDescription entity, EntityAccess access, JavaTypeDeclaration type) {
        String className = entity.getClassName();
        List<Parameter> parameters = new ArrayList<>(List.of(keyParameter(entity, "The " + words(keyOf(entity)) + " of the " + words(entity.getClassName()))));
        parameters.addAll(valueParameters(entity, true));
        CodeBlock.Builder code = CodeBlock.builder();
        boolean versioned = this.description.getLocking() == LockingType.OPTIMISTIC;
        if (versioned) {
            parameters.add(parameter("version", "java.lang.Long", List.of(),
                    "The version of the " + words(className) + " when it was read. If it has changed since, nothing is updated", false));
        }
        CodeBlock record = toRecord(entity, access, "changed", versioned, parameters, code);
        if (versioned && !received(entity).isDto()) {
            code.addStatement("$L.setVersion(version)", record);
        }
        code.add(access.update(record, keyOf(entity), returned(entity)::returnFrom));
        addTool(type, "update-" + separate(className, "-"), "Changes a " + words(className) + " and returns it. What is left out stays the same", false, true, access,
                JavaMethodDeclaration.method("update" + className)
                        .modifiers(PUBLIC)
                        .returning(returned(entity).type())
                        .parameters(parameters.toArray(Parameter[]::new))
                        .body(code.build()));
    }

    private void addDeleteEntityByIdMethod(DomainClassDescription entity, EntityAccess access, JavaTypeDeclaration type) {
        String className = entity.getClassName();
        addTool(type, "delete-" + separate(className, "-") + "-by-id", "Deletes the " + words(className) + " with this " + words(keyOf(entity)), false, true, access,
                JavaMethodDeclaration.method("delete" + className + "ById")
                        .modifiers(PUBLIC)
                        .returning("String")
                        .parameters(keyParameter(entity, "The " + words(keyOf(entity)) + " of the " + words(entity.getClassName())))
                        // Getting it first fails for an id that does not exist
                        .body(CodeBlock.builder()
                                .addStatement(access.find(keyOf(entity)))
                                .add(access.delete(keyOf(entity)))
                                .addStatement("return $S", className + " deleted")
                                .build()));
    }

    /**
     * Adds a method that makes an entity of the parameters that create and update share.
     */
    private void addToEntityMethod(DomainClassDescription entity, JavaTypeDeclaration type) {
        String className = entity.getClassName();
        type.addMethodDeclaration(JavaMethodDeclaration.method("to" + className)
                .modifiers(PRIVATE)
                .returning(getDomainClass(className))
                .parameters(valueParameters(entity, false).toArray(Parameter[]::new))
                // Not just the name of the entity, a field can have that name too
                .body(Payload.toRecord(this.description, className, "made" + className, received(entity).values(), received(entity).links(), "")));
    }

    /**
     * Return the record that the parameters of a tool describe.
     * @param isChanged whether something is set in it before it is saved, which needs a variable. A DTO has it already
     */
    private CodeBlock toRecord(DomainClassDescription entity, EntityAccess access, String verb, boolean isChanged, List<Parameter> parameters, CodeBlock.Builder code) {
        String className = entity.getClassName();
        Payload received = received(entity);
        List<String> names = parameters.stream().map(Parameter::getName).toList();
        CodeBlock record = received.isDto()
                ? CodeBlock.of("new $T($L).to$L()", ClassName.of(received.type()), received.components().stream().map(Parameter::getName)
                        .map(name -> names.contains(name) ? name : "null").collect(Collectors.joining(", ")), className)
                : CodeBlock.of("to$L($L)", className, valueParameters(entity, false).stream().map(Parameter::getName).collect(Collectors.joining(", ")));
        return isChanged && !received.isDto() ? EntityAccess.declare(getDomainClass(className), verb + className, record, code)
                : access.refer(record, verb + className, code);
    }

    private List<Parameter> valueParameters(DomainClassDescription entity, boolean isTool) {
        List<Parameter> parameters = new ArrayList<>();
        String name = words(entity.getClassName());
        for (FieldDescription field : received(entity).values()) {
            parameters.add(isTool ? parameter(field.getFieldName(), field.getClassType(), List.of(), "The " + words(field.getFieldName()) + " of the " + name, false)
                    : Parameter.of(field.getFieldName(), field.getClassType()));
        }
        for (AssociationField link : received(entity).links()) {
            FieldDescription key = Payload.keyOf(this.description, link.type());
            Parameter plain = Payload.parameterOf(this.description, link);
            String text = link.many()
                    ? "The " + words(plural(key.getFieldName())) + " of all " + words(link.name()) + " of the " + name
                    : "The " + words(key.getFieldName()) + " of the " + words(link.name()) + " of the " + name;
            parameters.add(isTool ? parameter(plain.getName(), plain.getType(), plain.getGenerics(), text, false) : plain);
        }
        return parameters;
    }

    private Parameter keyParameter(DomainClassDescription entity, String text) {
        return parameter(keyOf(entity), entity.getPrimaryKeyField().getClassType(), List.of(), text, true);
    }

    private Parameter parameter(String name, String type, List<String> generics, String text, boolean required) {
        return Parameter.builder(name)
                .type(type)
                .generics(generics)
                .annotate(ClassName.of(this.annotations + "McpToolParam"), annotation -> {
                    annotation.set("description", text);
                    // They are required unless it says so
                    if (!required) annotation.set("required", false);
                })
                .build();
    }

    /**
     * Adds a tool. The hints tell the assistant what it can use freely, and what it had better ask about.
     */
    private void addTool(JavaTypeDeclaration type, String name, String text, boolean readOnly, boolean destructive, EntityAccess access, JavaMethodDeclaration method) {
        method.annotations().add(ClassName.of(this.annotations + "McpTool"), annotation -> annotation
                .set("name", name)
                .set("description", text)
                .set("annotations", Annotation.of(ClassName.of(this.annotations + "McpTool.McpAnnotations"))
                        .set("readOnlyHint", readOnly)
                        .set("destructiveHint", destructive)
                        .set("openWorldHint", false)
                        .build()));
        access.addTransaction(method, readOnly);
        type.addMethodDeclaration(method);
    }

    private Payload received(DomainClassDescription entity) {
        return Payload.received(this.description, entity);
    }

    private Payload returned(DomainClassDescription entity) {
        return Payload.returned(this.description, entity);
    }

    private String keyOf(DomainClassDescription entity) {
        return entity.getPrimaryKeyField().getFieldName();
    }

    private String getDomainClass(String className) {
        return Layer.DOMAIN.typeOf(this.description, className);
    }

    private static String words(String name) {
        return separate(name, " ");
    }

    private static String separate(String name, String separator) {
        return AssociationField.separate(name, separator);
    }
}
