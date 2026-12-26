package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.*;
import io.spring.initializr.generator.language.java.JavaCompilationUnit;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.contributor.ProjectContributor;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static java.lang.reflect.Modifier.INTERFACE;
import static java.lang.reflect.Modifier.PUBLIC;

public class RepositorySourceCodeContributor<T extends TypeDeclaration, C extends CompilationUnit<T>, S extends SourceCode<T, C>> implements ProjectContributor {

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


    public RepositorySourceCodeContributor(SourceCodeWriter<S> sourceCodeWriter, Supplier<S> sourceFactory, ProjectDescription description) {
        this.sourceCodeWriter = sourceCodeWriter;
        this.sourceFactory = sourceFactory;
        this.description = description;
        this.domainClassDescriptions = description.getDomainClassDescriptions();
    }

    @Override
    public void contribute(Path projectRoot) throws IOException {
        S sourceCode = this.sourceFactory.get();

        for (DomainClassDescription domainClassDescription : domainClassDescriptions) {
            JavaCompilationUnit repositoryCompilationUnit = (JavaCompilationUnit) sourceCode.createCompilationUnit(
                    Layer.REPOSITORY.packageOf(this.description, domainClassDescription.getClassName()),
                    domainClassDescription.getClassName() + "Repository");
            JavaTypeDeclaration repositoryTypeDeclaration = repositoryCompilationUnit.createTypeDeclaration(
                    domainClassDescription.getClassName() + "Repository");
            repositoryTypeDeclaration.annotations().add(ClassName.of("org.springframework.stereotype.Repository"));
            repositoryTypeDeclaration.extend(domainClassDescription.isInMongo() ? "org.springframework.data.mongodb.repository.MongoRepository"
                    : "org.springframework.data.jpa.repository.JpaRepository");
            repositoryTypeDeclaration.extendedGenerics(
                    Layer.DOMAIN.typeOf(this.description, domainClassDescription.getClassName()),
                    domainClassDescription.getPrimaryKeyField().getClassType()
            );
            repositoryTypeDeclaration.modifiers(PUBLIC | INTERFACE);
            if (domainClassDescription.isInMongo()) {
                addExistsMethods(domainClassDescription, repositoryTypeDeclaration);
                continue;
            }
            if (CacheContributor.isCached(this.description)) {
                addCachedFindAllMethod(domainClassDescription, repositoryTypeDeclaration);
            }
            if (this.description.getLocking() == LockingType.PESSIMISTIC) {
                addFindByIdForUpdateMethod(domainClassDescription, repositoryTypeDeclaration);
            }
        }

        this.sourceCodeWriter.writeTo(
                this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage()),
                sourceCode);
    }

    /**
     * Hibernate only looks for a record by its key in the cache, unless a query asks for it.
     */
    private void addCachedFindAllMethod(DomainClassDescription domainClassDescription, JavaTypeDeclaration repositoryTypeDeclaration) {
        JavaMethodDeclaration findAll = JavaMethodDeclaration.method("findAll")
                .returning("java.util.List")
                .returnGenerics(Layer.DOMAIN.typeOf(this.description, domainClassDescription.getClassName()))
                .withoutBody();
        findAll.annotations().add(ClassName.of(Override.class));
        findAll.annotations().add(ClassName.of("org.springframework.data.jpa.repository.QueryHints"),
                (annotation) -> annotation.set("value", Annotation.of(ClassName.of("jakarta.persistence.QueryHint"))
                        .set("name", "org.hibernate.cacheable").set("value", "true").build()));
        repositoryTypeDeclaration.addMethodDeclaration(findAll);
    }

    private void addFindByIdForUpdateMethod(DomainClassDescription domainClassDescription, JavaTypeDeclaration repositoryTypeDeclaration) {
        String className = domainClassDescription.getClassName();
        FieldDescription primaryKey = domainClassDescription.getPrimaryKeyField();
        JavaMethodDeclaration findByIdForUpdate = JavaMethodDeclaration.method("findByIdForUpdate")
                .returning("java.util.Optional")
                .returnGenerics(Layer.DOMAIN.typeOf(this.description, className))
                .parameters(Parameter.builder("id")
                        .type(primaryKey.getClassType())
                        .annotate(ClassName.of("org.springframework.data.repository.query.Param"),
                                (annotation) -> annotation.set("value", "id"))
                        .build())
                .withoutBody();
        findByIdForUpdate.annotations().add(ClassName.of("org.springframework.data.jpa.repository.Lock"),
                (annotation) -> annotation.set("value", CodeBlock.of("$T.PESSIMISTIC_WRITE", ClassName.of("jakarta.persistence.LockModeType"))));
        findByIdForUpdate.annotations().add(ClassName.of("org.springframework.data.jpa.repository.Query"),
                (annotation) -> annotation.set("value", "select e from " + className + " e where e." + primaryKey.getFieldName() + " = :id"));
        repositoryTypeDeclaration.addMethodDeclaration(findByIdForUpdate);
    }

    /**
     * MongoDB does not know which records refer to one that is deleted, so it is asked.
     */
    private void addExistsMethods(DomainClassDescription domainClassDescription, JavaTypeDeclaration repositoryTypeDeclaration) {
        AssociationField.of(domainClassDescription.getClassName(), this.description.getAssotiationDescriptions()).stream()
                .filter(AssociationField::isOwner)
                .forEach(link -> repositoryTypeDeclaration.addMethodDeclaration(JavaMethodDeclaration.method(nameExistsMethod(link.name()))
                        .returning("boolean")
                        .parameters(Parameter.of(link.type().toLowerCase(), Layer.DOMAIN.typeOf(this.description, link.type())))
                        .withoutBody()));
    }

    /**
     * Return the name of the method that tells whether an entity has a link to a record.
     */
    static String nameExistsMethod(String link) {
        // Spring Data takes two capitals at the start for the name as it is
        boolean hasSecondCapital = link.length() > 1 && Character.isUpperCase(link.charAt(1));
        return "existsBy" + (hasSecondCapital ? link : StringUtils.capitalize(link));
    }

    @Override
    public int getOrder() {
        return ProjectContributor.super.getOrder();
    }
}
