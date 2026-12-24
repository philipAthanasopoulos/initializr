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
            access.addFields(mcpServiceTypeDeclaration, saves);
            if (operations.contains(McpOperation.GET_ALL)) {
                addFindAllMethod(className, access, mcpServiceTypeDeclaration);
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
                addToEntityMethod(domainClassDescription, mcpServiceTypeDeclaration);
                access.addHelpers(mcpServiceTypeDeclaration);
            }
        }

        this.sourceCodeWriter.writeTo(
                this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage()),
                sourceCode);
    }

    private void addFindAllMethod(String className, EntityAccess access, JavaTypeDeclaration type) {
        addTool(type, "get-" + separate(plural(className), "-"), "Returns all " + separate(plural(className), " "), true, false, access,
                JavaMethodDeclaration.method("getAll" + plural(className))
                        .modifiers(PUBLIC)
                        .returning("java.util.List")
                        .returnGenerics(getDomainClass(className))
                        .body(CodeBlock.ofStatement("return $L", access.findAll())));
    }

    private void addGetEntityByIdMethod(DomainClassDescription entity, EntityAccess access, JavaTypeDeclaration type) {
        String className = entity.getClassName();
        addTool(type, "get-" + separate(className, "-") + "-by-id", "Returns the " + words(className) + " with this " + words(keyOf(entity)), true, false, access,
                JavaMethodDeclaration.method("get" + className + "ById")
                        .modifiers(PUBLIC)
                        .returning(getDomainClass(className))
                        .parameters(keyParameter(entity, "The " + words(keyOf(entity)) + " of the " + words(entity.getClassName())))
                        .body(CodeBlock.ofStatement("return $L", access.find(keyOf(entity)))));
    }

    private void addCreateEntityMethod(DomainClassDescription entity, EntityAccess access, JavaTypeDeclaration type) {
        String className = entity.getClassName();
        List<Parameter> parameters = new ArrayList<>();
        String record = "new" + className;
        CodeBlock.Builder code = CodeBlock.builder();
        if (entity.isPrimaryKeyGenerated() && EntityAccess.hasServices(this.description)) {
            record = toEntityCall(entity);
        } else {
            code.addStatement("$T $L = $L", ClassName.of(getDomainClass(className)), record, toEntityCall(entity));
        }
        if (!entity.isPrimaryKeyGenerated()) {
            String key = keyOf(entity);
            parameters.add(keyParameter(entity, "The " + words(key) + " of the new " + words(className)));
            code.addStatement("$L.set$L($L)", record, StringUtils.capitalize(key), key);
        }
        code.add(access.save(record, "return "));
        parameters.addAll(valueParameters(entity, true));
        addTool(type, "create-" + separate(className, "-"), "Creates a new " + words(className) + " and returns it", false, false, access,
                JavaMethodDeclaration.method("create" + className)
                        .modifiers(PUBLIC)
                        .returning(getDomainClass(className))
                        .parameters(parameters.toArray(Parameter[]::new))
                        .body(code.build()));
    }

    private void addUpdateEntityMethod(DomainClassDescription entity, EntityAccess access, JavaTypeDeclaration type) {
        String className = entity.getClassName();
        List<Parameter> parameters = new ArrayList<>(List.of(keyParameter(entity, "The " + words(keyOf(entity)) + " of the " + words(entity.getClassName()))));
        parameters.addAll(valueParameters(entity, true));
        String record = "changed" + className;
        CodeBlock.Builder code = CodeBlock.builder();
        boolean versioned = this.description.getLocking() == LockingType.OPTIMISTIC;
        if (!versioned && EntityAccess.hasServices(this.description)) {
            record = toEntityCall(entity);
        } else {
            code.addStatement("$T $L = $L", ClassName.of(getDomainClass(className)), record, toEntityCall(entity));
        }
        if (versioned) {
            parameters.add(parameter("version", "java.lang.Long", List.of(),
                    "The version of the " + words(className) + " when it was read. If it has changed since, nothing is updated", false));
            code.addStatement("$L.setVersion(version)", record);
        }
        code.add(access.update(record, keyOf(entity), "return "));
        addTool(type, "update-" + separate(className, "-"), "Changes a " + words(className) + " and returns it. What is left out stays the same", false, true, access,
                JavaMethodDeclaration.method("update" + className)
                        .modifiers(PUBLIC)
                        .returning(getDomainClass(className))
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
     * Adds a method that makes an entity of the parameters that create and update share. For linked entities it only
     * sets the key, the rest is looked up when it is saved.
     */
    private void addToEntityMethod(DomainClassDescription entity, JavaTypeDeclaration type) {
        String className = entity.getClassName();
        ClassName entityType = ClassName.of(getDomainClass(className));
        // Not just the name of the entity, a field can have that name too
        String made = "made" + className;
        CodeBlock.Builder code = CodeBlock.builder().addStatement("$T $L = new $T()", entityType, made, entityType);
        for (FieldDescription field : valuesOf(entity)) {
            code.addStatement("$L.set$L($L)", made, StringUtils.capitalize(field.getFieldName()), field.getFieldName());
        }
        for (AssociationField link : linksOf(entity)) {
            ClassName linkedType = ClassName.of(getDomainClass(link.type()));
            String key = StringUtils.capitalize(keyOf(getDescription(link.type())));
            code.add("if ($L != null) {\n", link.keyParameter());
            if (link.many()) {
                code.addStatement("\t$T<$T> linked$L = new $T<>()", ClassName.of("java.util.List"), linkedType, StringUtils.capitalize(link.name()), ClassName.of("java.util.ArrayList"))
                        .add("\tfor ($T linkedId : $L) {\n", ClassName.of(getDescription(link.type()).getPrimaryKeyField().getClassType()), link.keyParameter())
                        .addStatement("\t\t$T linked$L = new $T()", linkedType, link.type(), linkedType)
                        .addStatement("\t\tlinked$L.set$L(linkedId)", link.type(), key)
                        .addStatement("\t\tlinked$L.add(linked$L)", StringUtils.capitalize(link.name()), link.type())
                        .add("\t}\n")
                        .addStatement("\t$L.set$L(linked$L)", made, StringUtils.capitalize(link.name()), StringUtils.capitalize(link.name()));
            } else {
                code.addStatement("\t$T linked$L = new $T()", linkedType, link.type(), linkedType)
                        .addStatement("\tlinked$L.set$L($L)", link.type(), key, link.keyParameter())
                        .addStatement("\t$L.set$L(linked$L)", made, StringUtils.capitalize(link.name()), link.type());
            }
            code.add("}\n");
        }
        code.addStatement("return $L", made);
        type.addMethodDeclaration(JavaMethodDeclaration.method("to" + className)
                .modifiers(PRIVATE)
                .returning(getDomainClass(className))
                .parameters(valueParameters(entity, false).toArray(Parameter[]::new))
                .body(code.build()));
    }

    private String toEntityCall(DomainClassDescription entity) {
        return "to" + entity.getClassName() + "(" + String.join(", ", valueParameters(entity, false).stream().map(Parameter::getName).toList()) + ")";
    }

    private List<Parameter> valueParameters(DomainClassDescription entity, boolean isTool) {
        List<Parameter> parameters = new ArrayList<>();
        String name = words(entity.getClassName());
        for (FieldDescription field : valuesOf(entity)) {
            parameters.add(isTool ? parameter(field.getFieldName(), field.getClassType(), List.of(), "The " + words(field.getFieldName()) + " of the " + name, false)
                    : Parameter.of(field.getFieldName(), field.getClassType()));
        }
        for (AssociationField link : linksOf(entity)) {
            FieldDescription key = getDescription(link.type()).getPrimaryKeyField();
            String type = link.many() ? "java.util.List" : key.getClassType();
            List<String> generics = link.many() ? List.of(key.getClassType()) : List.of();
            String text = link.many()
                    ? "The " + words(plural(key.getFieldName())) + " of all " + words(link.name()) + " of the " + name
                    : "The " + words(key.getFieldName()) + " of the " + words(link.name()) + " of the " + name;
            parameters.add(isTool ? parameter(link.keyParameter(), type, generics, text, false)
                    : Parameter.of(link.keyParameter(), type, generics));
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

    private List<FieldDescription> valuesOf(DomainClassDescription entity) {
        return entity.getFields().stream().filter(field -> field != entity.getPrimaryKeyField()).toList();
    }

    private List<AssociationField> linksOf(DomainClassDescription entity) {
        // JPA only saves an association from the side that owns it
        return AssociationField.of(entity.getClassName(), this.description.getAssotiationDescriptions()).stream()
                .filter(AssociationField::isOwner).toList();
    }

    private DomainClassDescription getDescription(String className) {
        return this.domainClassDescriptions.stream().filter(entity -> entity.getClassName().equals(className)).findFirst().orElseThrow();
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
