package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.*;
import io.spring.initializr.generator.language.java.JavaCompilationUnit;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.AssociationDescription;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.contributor.ProjectContributor;
import org.atteo.evo.inflector.English;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static java.lang.reflect.Modifier.*;
import static org.atteo.evo.inflector.English.plural;

public class RestControllerSourceCodeContributor<T extends TypeDeclaration, C extends CompilationUnit<T>, S extends SourceCode<T, C>> implements ProjectContributor {

    public List<DomainClassDescription> getDomainClassDescriptions() {
        return domainClassDescriptions;
    }

    private List<DomainClassDescription> domainClassDescriptions = new ArrayList<>();
    private List<AssociationDescription> associationDescriptions = new ArrayList<>();
    private final SourceCodeWriter<S> sourceCodeWriter;
    private final Supplier<S> sourceFactory;
    private final ProjectDescription description;


    public RestControllerSourceCodeContributor(SourceCodeWriter<S> sourceCodeWriter, Supplier<S> sourceFactory, ProjectDescription description) {
        this.sourceCodeWriter = sourceCodeWriter;
        this.sourceFactory = sourceFactory;
        this.description = description;
        this.domainClassDescriptions = description.getDomainClassDescriptions();
        this.associationDescriptions = description.getAssotiationDescriptions();
    }

    @Override
    public void contribute(Path projectRoot) throws IOException {
        S sourceCode = this.sourceFactory.get();

        for (DomainClassDescription domainClassDescription : domainClassDescriptions) {
            if (domainClassDescription.isGenerateRestController()) {
                String domainClassName = domainClassDescription.getClassName();

                JavaCompilationUnit restControllerCompilationUnit = (JavaCompilationUnit) sourceCode
                        .createCompilationUnit(Layer.REST_CONTROLLER.packageOf(this.description, domainClassName), domainClassName + "Controller");
                JavaTypeDeclaration restControllerTypeDeclaration = restControllerCompilationUnit.createTypeDeclaration(domainClassName + "Controller");
                restControllerTypeDeclaration.modifiers(PUBLIC);
                restControllerTypeDeclaration.annotations().add(ClassName.of("org.springframework.web.bind.annotation.RestController"));
                restControllerTypeDeclaration.annotations().add(ClassName.of("org.springframework.web.bind.annotation.RequestMapping"),
                        (annotation) -> annotation.add("value", "/api/" + plural(domainClassName.toLowerCase())));

                EntityAccess access = EntityAccess.of(this.description, domainClassDescription);
                Payload received = Payload.received(this.description, domainClassDescription);
                Payload returned = Payload.returned(this.description, domainClassDescription);
                access.addFields(restControllerTypeDeclaration, true, true);
                addFindAllMethod(domainClassName, access, returned, restControllerTypeDeclaration);
                addGetEntityByIdMethod(domainClassDescription, access, returned, restControllerTypeDeclaration);
                addCreateEntityMethod(domainClassName, access, received, returned, restControllerTypeDeclaration);
                addUpdateEntityMethod(domainClassDescription, access, received, returned, restControllerTypeDeclaration);
                addDeleteEntityMethod(domainClassDescription, access, restControllerTypeDeclaration);
                access.addHelpers(restControllerTypeDeclaration);

                List<AssociationDescription> associationsDescirptionsOfGivenDomain = this.associationDescriptions.stream()
                        .filter(association -> domainClassName.equals(association.getFirstClassName()) || domainClassName.equals(association.getSecondClassName()))
                        .toList();

                for (AssociationDescription associationDescription : associationsDescirptionsOfGivenDomain) {
                    //TODO
                }
            }


        }

        this.sourceCodeWriter.writeTo(
                this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage()),
                sourceCode);
    }

    private void addFindAllMethod(String domainClassName, EntityAccess access, Payload returned, JavaTypeDeclaration restControllerTypeDeclaration) {
        CodeBlock code = EntityAccess.returning(returned.fromAll(access.findAll()));
        JavaMethodDeclaration getEntityByIdMethodDeclaration = JavaMethodDeclaration
                .method("getAll" + plural(domainClassName))
                .modifiers(PUBLIC)
                .returning("java.util.List")
                .returnGenerics(returned.type())
                .body(code);
        getEntityByIdMethodDeclaration.annotations().add(ClassName.of("org.springframework.web.bind.annotation.GetMapping"));
        access.addTransaction(getEntityByIdMethodDeclaration, true);
        restControllerTypeDeclaration.addMethodDeclaration(getEntityByIdMethodDeclaration);
    }

    private void addGetEntityByIdMethod(DomainClassDescription domainClassDescription, EntityAccess access, Payload returned, JavaTypeDeclaration restControllerTypeDeclaration) {
        String domainClassName = domainClassDescription.getClassName();
        CodeBlock code = returned.returnFrom(access.find("id"));
        JavaMethodDeclaration getEntityByIdMethodDeclaration = JavaMethodDeclaration
                .method("get" + domainClassName + "ById")
                .modifiers(PUBLIC)
                .returning(returned.type())
                .parameters(
                        Parameter.builder("id")
                                .type(domainClassDescription.getPrimaryKeyField().getClassType())
                                .annotate(ClassName.of("org.springframework.web.bind.annotation.PathVariable"))
                                .build()
                )
                .body(code);
        getEntityByIdMethodDeclaration.annotations().add(ClassName.of("org.springframework.web.bind.annotation.GetMapping"),
                (annotation) -> annotation.add("value", "/{id}"));
        access.addTransaction(getEntityByIdMethodDeclaration, true);
        restControllerTypeDeclaration.addMethodDeclaration(getEntityByIdMethodDeclaration);
    }

    private void addCreateEntityMethod(String domainClassName, EntityAccess access, Payload received, Payload returned, JavaTypeDeclaration restControllerTypeDeclaration) {
        CodeBlock.Builder code = CodeBlock.builder();
        code.add(access.save(received.toRecord("new", access, code), returned::returnFrom));
        JavaMethodDeclaration getEntityByIdMethodDeclaration = JavaMethodDeclaration
                .method("create" + domainClassName)
                .modifiers(PUBLIC)
                .returning(returned.type())
                .parameters(
                        Parameter.builder(received.parameter())
                                .type(received.type())
                                .annotate(ClassName.of("org.springframework.web.bind.annotation.RequestBody"))
                                .build()
                )
                .body(code.build());
        getEntityByIdMethodDeclaration.annotations().add(ClassName.of("org.springframework.web.bind.annotation.PostMapping"));
        access.addTransaction(getEntityByIdMethodDeclaration, false);
        restControllerTypeDeclaration.addMethodDeclaration(getEntityByIdMethodDeclaration);
    }

    private void addUpdateEntityMethod(DomainClassDescription domainClassDescription, EntityAccess access, Payload received, Payload returned, JavaTypeDeclaration restControllerTypeDeclaration) {
        String domainClassName = domainClassDescription.getClassName();
        CodeBlock.Builder code = CodeBlock.builder();
        code.add(access.update(received.toRecord("changed", access, code), "id", returned::returnFrom));
        JavaMethodDeclaration getEntityByIdMethodDeclaration = JavaMethodDeclaration
                .method("update" + domainClassName)
                .modifiers(PUBLIC)
                .returning(returned.type())
                .parameters(
                        Parameter.builder(received.parameter())
                                .type(received.type())
                                .annotate(ClassName.of("org.springframework.web.bind.annotation.RequestBody"))
                                .build(),

                        Parameter.builder("id")
                                .type(domainClassDescription.getPrimaryKeyField().getClassType())
                                .annotate(ClassName.of("org.springframework.web.bind.annotation.PathVariable"))
                                .build()
                )
                .body(code.build());
        getEntityByIdMethodDeclaration.annotations().add(ClassName.of("org.springframework.web.bind.annotation.PatchMapping"),
                (annotation) -> annotation.add("value", "/{id}"));
        access.addTransaction(getEntityByIdMethodDeclaration, false);
        restControllerTypeDeclaration.addMethodDeclaration(getEntityByIdMethodDeclaration);
    }

    private void addDeleteEntityMethod(DomainClassDescription domainClassDescription, EntityAccess access, JavaTypeDeclaration restControllerTypeDeclaration) {

        String domainClassName = domainClassDescription.getClassName();
        CodeBlock code = access.delete("id");
        JavaMethodDeclaration getEntityByIdMethodDeclaration = JavaMethodDeclaration
                .method("delete" + domainClassName + "ById")
                .modifiers(PUBLIC)
                .returning("void")
                .parameters(
                        Parameter.builder("id")
                                .type(domainClassDescription.getPrimaryKeyField().getClassType())
                                .annotate(ClassName.of("org.springframework.web.bind.annotation.PathVariable"))
                                .build()
                )
                .body(code);
        getEntityByIdMethodDeclaration.annotations().add(ClassName.of("org.springframework.web.bind.annotation.DeleteMapping"),
                (annotation) -> annotation.add("value", "/{id}"));
        access.addTransaction(getEntityByIdMethodDeclaration, false);
        restControllerTypeDeclaration.addMethodDeclaration(getEntityByIdMethodDeclaration);
    }

    @Override
    public int getOrder() {
        return ProjectContributor.super.getOrder();
    }

}
