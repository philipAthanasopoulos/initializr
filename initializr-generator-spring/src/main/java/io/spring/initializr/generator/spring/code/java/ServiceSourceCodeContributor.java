package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.*;
import io.spring.initializr.generator.language.java.JavaCompilationUnit;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.contributor.ProjectContributor;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static java.lang.reflect.Modifier.*;
import static org.atteo.evo.inflector.English.plural;

public class ServiceSourceCodeContributor<T extends TypeDeclaration, C extends CompilationUnit<T>, S extends SourceCode<T, C>> implements ProjectContributor {

    public List<DomainClassDescription> getDomainClassDescriptions() {
        return domainClassDescriptions;
    }

    public void setDomainClassDescriptions(List<DomainClassDescription> domainClassDescriptions) {
        this.domainClassDescriptions = domainClassDescriptions;
    }

    private List<DomainClassDescription> domainClassDescriptions = new ArrayList<>();
    private final SourceCodeWriter<S> sourceCodeWriter;
    private final Supplier<S> sourceFactory;
    private final ProjectDescription description;


    public ServiceSourceCodeContributor(SourceCodeWriter<S> sourceCodeWriter, Supplier<S> sourceFactory, ProjectDescription description) {
        this.sourceCodeWriter = sourceCodeWriter;
        this.sourceFactory = sourceFactory;
        this.description = description;
        this.domainClassDescriptions = description.getDomainClassDescriptions();
    }

    @Override
    public void contribute(Path projectRoot) throws IOException {
        S sourceCode = this.sourceFactory.get();

        for (DomainClassDescription domainClassDescription : domainClassDescriptions) {
            if (domainClassDescription.hasController() && EntityAccess.hasServices(this.description)) {
                addService(domainClassDescription, sourceCode);
            }
        }

        this.sourceCodeWriter.writeTo(
                this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage()),
                sourceCode);
    }

    private void addService(DomainClassDescription entity, S sourceCode) {
        String className = entity.getClassName();
        String record = className.toLowerCase();
        String domainType = Layer.DOMAIN.typeOf(this.description, className);
        Parameter id = Parameter.of("id", entity.getPrimaryKeyField().getClassType());

        JavaCompilationUnit unit = (JavaCompilationUnit) sourceCode.createCompilationUnit(Layer.SERVICE.packageOf(this.description, className), className + "Service");
        JavaTypeDeclaration type = unit.createTypeDeclaration(className + "Service");
        type.modifiers(PUBLIC);
        type.annotations().add(ClassName.of("org.springframework.stereotype.Service"));

        RepositoryAccess records = new RepositoryAccess(this.description, entity);
        records.addFields(type, true, true);
        addMethod(type, records, true, JavaMethodDeclaration.method("getAll" + plural(className))
                .modifiers(PUBLIC)
                .returning("java.util.List")
                .returnGenerics(domainType)
                .body(CodeBlock.ofStatement("return $L", records.findAll())));
        addMethod(type, records, true, JavaMethodDeclaration.method("get" + className + "ById")
                .modifiers(PUBLIC)
                .returning(domainType)
                .parameters(id)
                .body(CodeBlock.ofStatement("return $L", records.find("id"))));
        addMethod(type, records, false, JavaMethodDeclaration.method("save" + className)
                .modifiers(PUBLIC)
                .returning(domainType)
                .parameters(Parameter.of(record, domainType))
                .body(records.save(CodeBlock.of("$L", record), EntityAccess::returning)));
        addMethod(type, records, false, JavaMethodDeclaration.method("update" + className)
                .modifiers(PUBLIC)
                .returning(domainType)
                .parameters(Parameter.of(record, domainType), id)
                .body(records.update(CodeBlock.of("$L", record), "id", EntityAccess::returning, CodeBlock.of("get$LById(id)", className))));
        addMethod(type, records, false, JavaMethodDeclaration.method("delete" + className + "ById")
                .modifiers(PUBLIC)
                .returning("void")
                .parameters(id)
                .body(records.delete("id")));
        records.addHelpers(type);
    }

    private static void addMethod(JavaTypeDeclaration type, RepositoryAccess records, boolean readOnly, JavaMethodDeclaration method) {
        records.addTransaction(method, readOnly);
        type.addMethodDeclaration(method);
    }

    @Override
    public int getOrder() {
        return ProjectContributor.super.getOrder();
    }
}
