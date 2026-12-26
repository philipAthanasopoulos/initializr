package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.*;
import io.spring.initializr.generator.language.java.JavaCompilationUnit;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.contributor.ProjectContributor;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static java.lang.reflect.Modifier.*;

/**
 * Writes the controllers that answer the queries and mutations of the {@link GraphQlSchema}.
 */
class GraphQlControllerSourceCodeContributor<T extends TypeDeclaration, C extends CompilationUnit<T>, S extends SourceCode<T, C>> implements ProjectContributor {

    private static final String ANNOTATIONS = "org.springframework.graphql.data.method.annotation.";

    private final SourceCodeWriter<S> sourceCodeWriter;
    private final Supplier<S> sourceFactory;
    private final ProjectDescription description;
    private final GraphQlSchema schema;

    GraphQlControllerSourceCodeContributor(SourceCodeWriter<S> sourceCodeWriter, Supplier<S> sourceFactory, ProjectDescription description) {
        this.sourceCodeWriter = sourceCodeWriter;
        this.sourceFactory = sourceFactory;
        this.description = description;
        this.schema = new GraphQlSchema(description);
    }

    @Override
    public void contribute(Path projectRoot) throws IOException {
        S sourceCode = this.sourceFactory.get();

        for (DomainClassDescription entity : this.schema.getEntities()) {
            String name = entity.getClassName() + "GraphQlController";
            JavaCompilationUnit unit = (JavaCompilationUnit) sourceCode.createCompilationUnit(Layer.GRAPHQL_CONTROLLER.packageOf(this.description, entity.getClassName()), name);
            JavaTypeDeclaration type = unit.createTypeDeclaration(name);
            type.modifiers(PUBLIC);
            type.annotations().add(ClassName.of("org.springframework.stereotype.Controller"));

            EntityAccess access = EntityAccess.of(this.description, entity);
            access.addFields(type, true, true);
            addQueries(entity, access, type);
            addCreateMethod(entity, access, type);
            if (this.schema.hasInput(entity)) {
                addUpdateMethod(entity, access, type);
            }
            addDeleteMethod(entity, access, type);
            access.addHelpers(type);
        }

        this.sourceCodeWriter.writeTo(
                this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage()),
                sourceCode);
    }

    private void addQueries(DomainClassDescription entity, EntityAccess access, JavaTypeDeclaration type) {
        addMethod(type, "QueryMapping", access, JavaMethodDeclaration.method(this.schema.listNameOf(entity))
                .modifiers(PUBLIC)
                .returning("java.util.List")
                .returnGenerics(getDomainClass(entity))
                .body(CodeBlock.ofStatement("return $L", access.findAll())));
        addMethod(type, "QueryMapping", access, JavaMethodDeclaration.method(GraphQlSchema.nameOf(entity))
                .modifiers(PUBLIC)
                .returning(getDomainClass(entity))
                .parameters(keyParameter(entity))
                .body(CodeBlock.ofStatement("return $L", access.find(GraphQlSchema.keyArgumentOf(entity)))));
    }

    private void addCreateMethod(DomainClassDescription entity, EntityAccess access, JavaTypeDeclaration type) {
        List<Parameter> parameters = new ArrayList<>();
        CodeBlock.Builder code = CodeBlock.builder();
        boolean hasKey = !entity.isPrimaryKeyGenerated();
        if (hasKey) {
            parameters.add(keyParameter(entity));
        }
        CodeBlock record = CodeBlock.of("input");
        if (this.schema.hasInput(entity)) {
            parameters.add(argument("input", this.schema.received(entity).type()));
            record = readInput(entity, access, "new", hasKey, code);
        } else {
            code.addStatement("$T input = new $T()", ClassName.of(getDomainClass(entity)), ClassName.of(getDomainClass(entity)));
        }
        if (hasKey) {
            code.addStatement("$L.set$L($L)", record, StringUtils.capitalize(entity.getPrimaryKeyField().getFieldName()), GraphQlSchema.keyArgumentOf(entity));
        }
        code.add(access.save(record, EntityAccess::returning));
        addMethod(type, "MutationMapping", access, JavaMethodDeclaration.method("create" + entity.getClassName())
                .modifiers(PUBLIC)
                .returning(getDomainClass(entity))
                .parameters(parameters.toArray(Parameter[]::new))
                .body(code.build()));
    }

    private void addUpdateMethod(DomainClassDescription entity, EntityAccess access, JavaTypeDeclaration type) {
        List<Parameter> parameters = new ArrayList<>(List.of(keyParameter(entity), argument("input", this.schema.received(entity).type())));
        CodeBlock.Builder code = CodeBlock.builder();
        CodeBlock record = readInput(entity, access, "changed", this.schema.isVersioned(), code);
        if (this.schema.isVersioned()) {
            parameters.add(argument("version", "java.lang.Long"));
            code.addStatement("$L.setVersion(version)", record);
        }
        code.add(access.update(record, GraphQlSchema.keyArgumentOf(entity), EntityAccess::returning));
        addMethod(type, "MutationMapping", access, JavaMethodDeclaration.method("update" + entity.getClassName())
                .modifiers(PUBLIC)
                .returning(getDomainClass(entity))
                .parameters(parameters.toArray(Parameter[]::new))
                .body(code.build()));
    }

    /**
     * Return the record in the input.
     * @param isChanged whether something is set in it before it is saved, which needs a variable
     */
    private CodeBlock readInput(DomainClassDescription entity, EntityAccess access, String verb, boolean isChanged, CodeBlock.Builder code) {
        Payload received = this.schema.received(entity);
        CodeBlock record = received.toRecord("input");
        if (!received.isDto()) {
            return record;
        }
        String variable = verb + entity.getClassName();
        return isChanged ? EntityAccess.declare(getDomainClass(entity), variable, record, code) : access.refer(record, variable, code);
    }

    private void addDeleteMethod(DomainClassDescription entity, EntityAccess access, JavaTypeDeclaration type) {
        String key = GraphQlSchema.keyArgumentOf(entity);
        addMethod(type, "MutationMapping", access, JavaMethodDeclaration.method("delete" + entity.getClassName())
                .modifiers(PUBLIC)
                .returning("java.lang.Boolean")
                .parameters(keyParameter(entity))
                // Getting it first fails for a key that does not exist
                .body(CodeBlock.builder()
                        .addStatement(access.find(key))
                        .add(access.delete(key))
                        .addStatement("return true")
                        .build()));
    }

    private static void addMethod(JavaTypeDeclaration type, String annotation, EntityAccess access, JavaMethodDeclaration method) {
        method.annotations().add(ClassName.of(ANNOTATIONS + annotation));
        access.addTransaction(method, annotation.equals("QueryMapping"));
        type.addMethodDeclaration(method);
    }

    private static Parameter keyParameter(DomainClassDescription entity) {
        return argument(GraphQlSchema.keyArgumentOf(entity), entity.getPrimaryKeyField().getClassType());
    }

    private static Parameter argument(String name, String type) {
        return Parameter.builder(name).type(type).annotate(ClassName.of(ANNOTATIONS + "Argument")).build();
    }

    private String getDomainClass(DomainClassDescription entity) {
        return Layer.DOMAIN.typeOf(this.description, entity.getClassName());
    }

}
