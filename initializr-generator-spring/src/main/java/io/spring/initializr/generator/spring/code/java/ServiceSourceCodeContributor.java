package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.*;
import io.spring.initializr.generator.language.java.JavaCompilationUnit;
import io.spring.initializr.generator.language.java.JavaFieldDeclaration;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.contributor.ProjectContributor;
import org.atteo.evo.inflector.English;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static java.lang.reflect.Modifier.*;
import static org.atteo.evo.inflector.English.plural;

public class ServiceSourceCodeContributor<T extends TypeDeclaration, C extends CompilationUnit<T>, S extends SourceCode<T, C>> implements ProjectContributor {

    private static final ClassName RESPONSE_STATUS_EXCEPTION = ClassName.of("org.springframework.web.server.ResponseStatusException");
    private static final ClassName HTTP_STATUS = ClassName.of("org.springframework.http.HttpStatus");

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
            if (domainClassDescription.isGenerateFrontendController() || domainClassDescription.isGenerateRestController()) {
                JavaCompilationUnit serviceCompilationUnit = (JavaCompilationUnit) sourceCode.
                        createCompilationUnit(this.description.getPackageName() + ".services", domainClassDescription.getClassName() + "Service");
                JavaTypeDeclaration serviceTypeDeclaration = serviceCompilationUnit.createTypeDeclaration(domainClassDescription.getClassName() + "Service");
                serviceTypeDeclaration.modifiers(PUBLIC);
                serviceTypeDeclaration.annotations().add(ClassName.of("org.springframework.stereotype.Service"));

                JavaFieldDeclaration repositoryFieldDeclaration = createRepositoryFieldDeclaration(domainClassDescription, serviceTypeDeclaration);

                addAutowiredConstructor(serviceTypeDeclaration, repositoryFieldDeclaration);
                addFindAllMethod(domainClassDescription, repositoryFieldDeclaration, serviceTypeDeclaration);
                addGetByIdMethod(domainClassDescription, repositoryFieldDeclaration, serviceTypeDeclaration);
                addSaveMethod(domainClassDescription, repositoryFieldDeclaration, serviceTypeDeclaration);
                addUpdateMethod(domainClassDescription, repositoryFieldDeclaration, serviceTypeDeclaration);
                addDeleteByIdMethod(domainClassDescription, repositoryFieldDeclaration, serviceTypeDeclaration);
            }
        }

        this.sourceCodeWriter.writeTo(
                this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage()),
                sourceCode);
    }

    private void addFindAllMethod(DomainClassDescription domainClassDescription, JavaFieldDeclaration repositoryFieldDeclaration, JavaTypeDeclaration serviceTypeDeclaration) {
        CodeBlock code = CodeBlock.ofStatement("return $L.findAll()", repositoryFieldDeclaration.getName());
        JavaMethodDeclaration getEntityByIdMethodDeclaration = JavaMethodDeclaration
                .method("getAll" + plural(domainClassDescription.getClassName()))
                .modifiers(PUBLIC)
                .returning("java.util.List")
                .returnGenerics(domainClassDescription.getClassName())
                .body(code);
        serviceTypeDeclaration.addMethodDeclaration(getEntityByIdMethodDeclaration);
    }

    private JavaFieldDeclaration createRepositoryFieldDeclaration(DomainClassDescription domainClassDescription, JavaTypeDeclaration serviceTypeDeclaration) {
        JavaFieldDeclaration repositoryFieldDeclaration = JavaFieldDeclaration
                .field(domainClassDescription.getClassName().toLowerCase() + "Repository")
                .modifiers(PRIVATE | FINAL)
                .returning(this.description.getPackageName() + ".repositories." + domainClassDescription.getClassName() + "Repository");
        serviceTypeDeclaration.addFieldDeclaration(repositoryFieldDeclaration);
        return repositoryFieldDeclaration;
    }

    private void addAutowiredConstructor(JavaTypeDeclaration serviceTypeDeclaration, JavaFieldDeclaration repositoryFieldDeclaration) {
        CodeBlock code = CodeBlock.builder().addStatement("this.$L = $L", repositoryFieldDeclaration.getName(), repositoryFieldDeclaration.getName()).build();
        JavaMethodDeclaration autowiredConstructorDeclaration = JavaMethodDeclaration
                .method("")
                .modifiers(PUBLIC)
                .returning(serviceTypeDeclaration.getName())
                .parameters(Parameter.of(repositoryFieldDeclaration.getName(), repositoryFieldDeclaration.getReturnType()))
                .body(code);
        serviceTypeDeclaration.addMethodDeclaration(autowiredConstructorDeclaration);
    }


    private void addGetByIdMethod(DomainClassDescription domainClassDescription, JavaFieldDeclaration repositoryFieldDeclaration, JavaTypeDeclaration serviceTypeDeclaration) {
        CodeBlock code = CodeBlock.ofStatement("return this.$L.findById(id).orElseThrow(() -> new $T($T.NOT_FOUND))",
                repositoryFieldDeclaration.getName(), RESPONSE_STATUS_EXCEPTION, HTTP_STATUS);
        JavaMethodDeclaration getEntityByIdMethodDeclaration = JavaMethodDeclaration
                .method("get" + domainClassDescription.getClassName() + "ById")
                .modifiers(PUBLIC)
                .returning(getDomainClassImport(domainClassDescription))
                .parameters(
                        Parameter.of(
                                "id",
                                domainClassDescription.getPrimaryKeyField().getClassType()
                        )
                )
                .body(code);
        serviceTypeDeclaration.addMethodDeclaration(getEntityByIdMethodDeclaration);
    }

    private void addSaveMethod(DomainClassDescription domainClassDescription, JavaFieldDeclaration repositoryFieldDeclaration, JavaTypeDeclaration serviceTypeDeclaration) {
        CodeBlock code = CodeBlock.builder().addStatement("return this.$L.save($L)", repositoryFieldDeclaration.getName(), domainClassDescription.getClassName().toLowerCase()).build();
        JavaMethodDeclaration saveEntityMethodDeclaration = JavaMethodDeclaration
                .method("save" + domainClassDescription.getClassName())
                .modifiers(PUBLIC)
                .returning(getDomainClassImport(domainClassDescription))
                .parameters(Parameter.of(
                        domainClassDescription.getClassName().toLowerCase(),
                        getDomainClassImport(domainClassDescription)
                ))
                .body(code);

        serviceTypeDeclaration.addMethodDeclaration(saveEntityMethodDeclaration);
    }

    private void addUpdateMethod(DomainClassDescription domainClassDescription, JavaFieldDeclaration repositoryFieldDeclaration, JavaTypeDeclaration serviceTypeDeclaration) {
        String className = domainClassDescription.getClassName();
        String updated = className.toLowerCase();
        String existing = "existing" + className;

        CodeBlock.Builder code = CodeBlock.builder()
                .addStatement("$L $L = get$LById(id)", className, existing, className);
        for (String field : getUpdatableFields(domainClassDescription)) {
            code.add("if ($L.get$L() != null) {\n", updated, capitalize(field));
            code.addStatement("\t$L.set$L($L.get$L())", existing, capitalize(field), updated, capitalize(field));
            code.add("}\n");
        }
        code.addStatement("return this.$L.save($L)", repositoryFieldDeclaration.getName(), existing);

        JavaMethodDeclaration updateEntityMethodDeclaration = JavaMethodDeclaration
                .method("update" + className)
                .modifiers(PUBLIC)
                .returning(getDomainClassImport(domainClassDescription))
                .parameters(
                        Parameter.of(updated, getDomainClassImport(domainClassDescription)),
                        Parameter.of("id", domainClassDescription.getPrimaryKeyField().getClassType())
                )
                .body(code.build());

        serviceTypeDeclaration.addMethodDeclaration(updateEntityMethodDeclaration);
    }

    private List<String> getUpdatableFields(DomainClassDescription domainClassDescription) {
        // JPA only saves an association from the side that owns it
        return Stream.concat(
                domainClassDescription.getFields().stream().map(FieldDescription::getFieldName).filter(name -> !name.equals("id")),
                getAssociationFields(domainClassDescription).stream().filter(AssociationField::isOwner).map(AssociationField::name)
        ).toList();
    }

    private List<AssociationField> getAssociationFields(DomainClassDescription domainClassDescription) {
        return AssociationField.of(domainClassDescription.getClassName(), this.description.getAssotiationDescriptions());
    }

    private void addDeleteByIdMethod(DomainClassDescription domainClassDescription, JavaFieldDeclaration repositoryFieldDeclaration, JavaTypeDeclaration serviceTypeDeclaration) {
        CodeBlock delete = CodeBlock.ofStatement("this.$L.deleteById(id)", repositoryFieldDeclaration.getName());
        // The database refuses to delete what another table refers to
        boolean canBeInUse = getAssociationFields(domainClassDescription).stream().anyMatch(association -> !association.isOwner());
        CodeBlock code = canBeInUse ? CodeBlock.builder()
                .add("try {\n\t").add(delete)
                .add("} catch ($T | $T ex) {\n", ClassName.of("org.springframework.dao.DataIntegrityViolationException"),
                        // For a one to one association, Hibernate finds it before the database does
                        ClassName.of("org.springframework.dao.InvalidDataAccessApiUsageException"))
                .addStatement("\tthrow new $T($T.CONFLICT, $S, ex)", RESPONSE_STATUS_EXCEPTION, HTTP_STATUS,
                        domainClassDescription.getClassName() + " is still in use")
                .add("}\n")
                .build() : delete;
        JavaMethodDeclaration deleteEntityByIdMethod = JavaMethodDeclaration
                .method("delete" + domainClassDescription.getClassName() + "ById")
                .modifiers(PUBLIC)
                .returning("void")
                .parameters(
                        Parameter.of(
                                "id",
                                domainClassDescription.getPrimaryKeyField().getClassType()
                        )
                )
                .body(code);
        serviceTypeDeclaration.addMethodDeclaration(deleteEntityByIdMethod);
    }

    private String getDomainClassImport(DomainClassDescription domainClassDescription) {
        return this.description.getPackageName() + ".domain." + domainClassDescription.getClassName();
    }

    public String capitalize(String s) {
        return s.substring(0, 1).toUpperCase() + s.substring(1);
    }

    @Override
    public int getOrder() {
        return ProjectContributor.super.getOrder();
    }
}
