package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.*;
import io.spring.initializr.generator.language.java.JavaCompilationUnit;
import io.spring.initializr.generator.language.java.JavaFieldDeclaration;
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
import static org.atteo.evo.inflector.English.plural;

/**
 * Writes the controllers that answer the queries and mutations of the {@link GraphQlSchema}, on top of the services.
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
            JavaCompilationUnit unit = (JavaCompilationUnit) sourceCode.createCompilationUnit(this.description.getPackageName() + ".controllers.graphql", name);
            JavaTypeDeclaration type = unit.createTypeDeclaration(name);
            type.modifiers(PUBLIC);
            type.annotations().add(ClassName.of("org.springframework.stereotype.Controller"));

            addService(entity, type);
            addQueries(entity, type);
            addCreateMethod(entity, type);
            if (this.schema.hasInput(entity)) {
                addUpdateMethod(entity, type);
            }
            addDeleteMethod(entity, type);
        }

        this.sourceCodeWriter.writeTo(
                this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage()),
                sourceCode);
    }

    private void addService(DomainClassDescription entity, JavaTypeDeclaration type) {
        String name = serviceOf(entity);
        String serviceType = this.description.getPackageName() + ".services." + entity.getClassName() + "Service";
        type.addFieldDeclaration(JavaFieldDeclaration.field(name).modifiers(PRIVATE | FINAL).returning(serviceType));
        type.addMethodDeclaration(JavaMethodDeclaration.method("")
                .modifiers(PUBLIC)
                .returning(type.getName())
                .parameters(Parameter.of(name, serviceType))
                .body(CodeBlock.ofStatement("this.$L = $L", name, name)));
    }

    private void addQueries(DomainClassDescription entity, JavaTypeDeclaration type) {
        String className = entity.getClassName();
        addMethod(type, "QueryMapping", JavaMethodDeclaration.method(this.schema.listNameOf(entity))
                .modifiers(PUBLIC)
                .returning("java.util.List")
                .returnGenerics(getDomainClass(entity))
                .body(CodeBlock.ofStatement("return this.$L.getAll$L()", serviceOf(entity), plural(className))));
        addMethod(type, "QueryMapping", JavaMethodDeclaration.method(GraphQlSchema.nameOf(entity))
                .modifiers(PUBLIC)
                .returning(getDomainClass(entity))
                .parameters(keyParameter(entity))
                .body(CodeBlock.ofStatement("return this.$L.get$LById($L)", serviceOf(entity), className, GraphQlSchema.keyArgumentOf(entity))));
    }

    private void addCreateMethod(DomainClassDescription entity, JavaTypeDeclaration type) {
        List<Parameter> parameters = new ArrayList<>();
        CodeBlock.Builder code = CodeBlock.builder();
        if (!entity.isPrimaryKeyGenerated()) {
            parameters.add(keyParameter(entity));
        }
        if (this.schema.hasInput(entity)) {
            parameters.add(argument("input", getDomainClass(entity)));
        } else {
            code.addStatement("$T input = new $T()", ClassName.of(getDomainClass(entity)), ClassName.of(getDomainClass(entity)));
        }
        if (!entity.isPrimaryKeyGenerated()) {
            code.addStatement("input.set$L($L)", StringUtils.capitalize(entity.getPrimaryKeyField().getFieldName()), GraphQlSchema.keyArgumentOf(entity));
        }
        code.addStatement("return this.$L.save$L(input)", serviceOf(entity), entity.getClassName());
        addMethod(type, "MutationMapping", JavaMethodDeclaration.method("create" + entity.getClassName())
                .modifiers(PUBLIC)
                .returning(getDomainClass(entity))
                .parameters(parameters.toArray(Parameter[]::new))
                .body(code.build()));
    }

    private void addUpdateMethod(DomainClassDescription entity, JavaTypeDeclaration type) {
        List<Parameter> parameters = new ArrayList<>(List.of(keyParameter(entity), argument("input", getDomainClass(entity))));
        CodeBlock.Builder code = CodeBlock.builder();
        if (this.schema.isVersioned()) {
            parameters.add(argument("version", "java.lang.Long"));
            code.addStatement("input.setVersion(version)");
        }
        code.addStatement("return this.$L.update$L(input, $L)", serviceOf(entity), entity.getClassName(), GraphQlSchema.keyArgumentOf(entity));
        addMethod(type, "MutationMapping", JavaMethodDeclaration.method("update" + entity.getClassName())
                .modifiers(PUBLIC)
                .returning(getDomainClass(entity))
                .parameters(parameters.toArray(Parameter[]::new))
                .body(code.build()));
    }

    private void addDeleteMethod(DomainClassDescription entity, JavaTypeDeclaration type) {
        String key = GraphQlSchema.keyArgumentOf(entity);
        addMethod(type, "MutationMapping", JavaMethodDeclaration.method("delete" + entity.getClassName())
                .modifiers(PUBLIC)
                .returning("java.lang.Boolean")
                .parameters(keyParameter(entity))
                // Getting it first fails for a key that does not exist
                .body(CodeBlock.builder()
                        .addStatement("this.$L.get$LById($L)", serviceOf(entity), entity.getClassName(), key)
                        .addStatement("this.$L.delete$LById($L)", serviceOf(entity), entity.getClassName(), key)
                        .addStatement("return true")
                        .build()));
    }

    private static void addMethod(JavaTypeDeclaration type, String annotation, JavaMethodDeclaration method) {
        method.annotations().add(ClassName.of(ANNOTATIONS + annotation));
        type.addMethodDeclaration(method);
    }

    private static Parameter keyParameter(DomainClassDescription entity) {
        return argument(GraphQlSchema.keyArgumentOf(entity), entity.getPrimaryKeyField().getClassType());
    }

    private static Parameter argument(String name, String type) {
        return Parameter.builder(name).type(type).annotate(ClassName.of(ANNOTATIONS + "Argument")).build();
    }

    private static String serviceOf(DomainClassDescription entity) {
        return entity.getClassName().toLowerCase() + "Service";
    }

    private String getDomainClass(DomainClassDescription entity) {
        return this.description.getPackageName() + ".domain." + entity.getClassName();
    }

}
