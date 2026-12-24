package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.*;
import io.spring.initializr.generator.language.java.JavaCompilationUnit;
import io.spring.initializr.generator.language.java.JavaFieldDeclaration;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.LockingType;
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
    private static final ClassName TRANSACTIONAL = ClassName.of("org.springframework.transaction.annotation.Transactional");

    private static final String CHANGED = " was changed by someone else in the meantime";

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

                JavaFieldDeclaration repositoryFieldDeclaration = createRepositoryFieldDeclaration(domainClassDescription.getClassName(), serviceTypeDeclaration);

                List<JavaFieldDeclaration> repositories = new ArrayList<>(List.of(repositoryFieldDeclaration));
                getAssociationFields(domainClassDescription).stream()
                        .filter(AssociationField::isOwner)
                        .map(AssociationField::type)
                        .distinct()
                        .filter(type -> !type.equals(domainClassDescription.getClassName()))
                        .forEach(type -> repositories.add(createRepositoryFieldDeclaration(type, serviceTypeDeclaration)));

                addAutowiredConstructor(serviceTypeDeclaration, repositories);
                addFindAllMethod(domainClassDescription, repositoryFieldDeclaration, serviceTypeDeclaration);
                addGetByIdMethod(domainClassDescription, repositoryFieldDeclaration, serviceTypeDeclaration);
                addSaveMethod(domainClassDescription, repositoryFieldDeclaration, serviceTypeDeclaration);
                addUpdateMethod(domainClassDescription, repositoryFieldDeclaration, serviceTypeDeclaration);
                addDeleteByIdMethod(domainClassDescription, repositoryFieldDeclaration, serviceTypeDeclaration);
                addLinkMethod(domainClassDescription, serviceTypeDeclaration);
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
        addTransaction(getEntityByIdMethodDeclaration, true);
        serviceTypeDeclaration.addMethodDeclaration(getEntityByIdMethodDeclaration);
    }

    private void addTransaction(JavaMethodDeclaration method, boolean readOnly) {
        if (this.description.isTransactional()) {
            method.annotations().add(TRANSACTIONAL, annotation -> {
                if (readOnly) annotation.set("readOnly", true);
            });
        }
    }

    private String getRepositoryName(String className) {
        return className.toLowerCase() + "Repository";
    }

    private JavaFieldDeclaration createRepositoryFieldDeclaration(String className, JavaTypeDeclaration serviceTypeDeclaration) {
        JavaFieldDeclaration repositoryFieldDeclaration = JavaFieldDeclaration
                .field(getRepositoryName(className))
                .modifiers(PRIVATE | FINAL)
                .returning(this.description.getPackageName() + ".repositories." + className + "Repository");
        serviceTypeDeclaration.addFieldDeclaration(repositoryFieldDeclaration);
        return repositoryFieldDeclaration;
    }

    private void addAutowiredConstructor(JavaTypeDeclaration serviceTypeDeclaration, List<JavaFieldDeclaration> repositories) {
        CodeBlock.Builder code = CodeBlock.builder();
        repositories.forEach(repository -> code.addStatement("this.$L = $L", repository.getName(), repository.getName()));
        JavaMethodDeclaration autowiredConstructorDeclaration = JavaMethodDeclaration
                .method("")
                .modifiers(PUBLIC)
                .returning(serviceTypeDeclaration.getName())
                .parameters(repositories.stream()
                        .map(repository -> Parameter.of(repository.getName(), repository.getReturnType()))
                        .toArray(Parameter[]::new))
                .body(code.build());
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
        addTransaction(getEntityByIdMethodDeclaration, true);
        serviceTypeDeclaration.addMethodDeclaration(getEntityByIdMethodDeclaration);
    }

    private void addSaveMethod(DomainClassDescription domainClassDescription, JavaFieldDeclaration repositoryFieldDeclaration, JavaTypeDeclaration serviceTypeDeclaration) {
        String className = domainClassDescription.getClassName();
        String saved = className.toLowerCase();
        CodeBlock.Builder code = CodeBlock.builder();
        // Without this, a record with the same key would be overwritten
        String key = domainClassDescription.getPrimaryKeyField().getFieldName();
        if (domainClassDescription.isPrimaryKeyGenerated()) {
            code.addStatement("$L.set$L(null)", saved, capitalize(key));
        } else {
            code.add("if ($L.get$L() == null) {\n", saved, capitalize(key))
                    .add("\t").add(refuse("BAD_REQUEST", "The " + key + " is missing"))
                    .add("}\n")
                    .add("if (this.$L.existsById($L.get$L())) {\n", repositoryFieldDeclaration.getName(), saved, capitalize(key))
                    .add("\t").add(refuse("CONFLICT", className + " already exists"))
                    .add("}\n");
        }
        if (this.description.getLocking() == LockingType.OPTIMISTIC) {
            // JPA takes a record that has a version for one that exists
            code.addStatement("$L.setVersion(null)", saved);
        }
        addLinkCall(domainClassDescription, code);
        code.addStatement("return this.$L.save($L)", repositoryFieldDeclaration.getName(), saved);
        JavaMethodDeclaration saveEntityMethodDeclaration = JavaMethodDeclaration
                .method("save" + domainClassDescription.getClassName())
                .modifiers(PUBLIC)
                .returning(getDomainClassImport(domainClassDescription))
                .parameters(Parameter.of(
                        domainClassDescription.getClassName().toLowerCase(),
                        getDomainClassImport(domainClassDescription)
                ))
                .body(code.build());

        addTransaction(saveEntityMethodDeclaration, false);
        serviceTypeDeclaration.addMethodDeclaration(saveEntityMethodDeclaration);
    }

    private void addUpdateMethod(DomainClassDescription domainClassDescription, JavaFieldDeclaration repositoryFieldDeclaration, JavaTypeDeclaration serviceTypeDeclaration) {
        String className = domainClassDescription.getClassName();
        String updated = className.toLowerCase();
        String existing = "existing" + className;

        LockingType locking = this.description.getLocking();
        CodeBlock.Builder code = CodeBlock.builder();
        if (locking == LockingType.PESSIMISTIC) {
            // Before anything else, so that nothing it read before is out of date
            code.addStatement("$L $L = this.$L.findByIdForUpdate(id).orElseThrow(() -> new $T($T.NOT_FOUND))", className, existing,
                    repositoryFieldDeclaration.getName(), RESPONSE_STATUS_EXCEPTION, HTTP_STATUS);
        } else {
            code.addStatement("$L $L = get$LById(id)", className, existing, className);
        }
        if (locking == LockingType.OPTIMISTIC) {
            code.add("if ($L.getVersion() != null && !$L.getVersion().equals($L.getVersion())) {\n", updated, updated, existing)
                    .add("\t").add(refuse("CONFLICT", className + CHANGED))
                    .add("}\n");
        }
        addLinkCall(domainClassDescription, code);
        for (String field : getUpdatableFields(domainClassDescription)) {
            code.add("if ($L.get$L() != null) {\n", updated, capitalize(field));
            code.addStatement("\t$L.set$L($L.get$L())", existing, capitalize(field), updated, capitalize(field));
            code.add("}\n");
        }
        if (locking == LockingType.OPTIMISTIC) {
            // Flushed here, because at the end of a transaction it is too late to catch it
            code.add("try {\n")
                    .addStatement("\treturn this.$L.saveAndFlush($L)", repositoryFieldDeclaration.getName(), existing)
                    .add("} catch ($T ex) {\n", ClassName.of("org.springframework.dao.OptimisticLockingFailureException"))
                    .add("\t").add(refuse("CONFLICT", className + CHANGED))
                    .add("}\n");
        } else {
            code.addStatement("return this.$L.save($L)", repositoryFieldDeclaration.getName(), existing);
        }

        JavaMethodDeclaration updateEntityMethodDeclaration = JavaMethodDeclaration
                .method("update" + className)
                .modifiers(PUBLIC)
                .returning(getDomainClassImport(domainClassDescription))
                .parameters(
                        Parameter.of(updated, getDomainClassImport(domainClassDescription)),
                        Parameter.of("id", domainClassDescription.getPrimaryKeyField().getClassType())
                )
                .body(code.build());

        addTransaction(updateEntityMethodDeclaration, false);
        serviceTypeDeclaration.addMethodDeclaration(updateEntityMethodDeclaration);
    }

    private List<String> getUpdatableFields(DomainClassDescription domainClassDescription) {
        // JPA only saves an association from the side that owns it
        return Stream.concat(
                domainClassDescription.getFields().stream().filter(field -> field != domainClassDescription.getPrimaryKeyField()).map(FieldDescription::getFieldName),
                getAssociationFields(domainClassDescription).stream().filter(AssociationField::isOwner).map(AssociationField::name)
        ).toList();
    }

    private List<AssociationField> getAssociationFields(DomainClassDescription domainClassDescription) {
        return AssociationField.of(domainClassDescription.getClassName(), this.description.getAssotiationDescriptions());
    }

    private CodeBlock refuse(String status, String reason) {
        return CodeBlock.ofStatement("throw new $T($T.$L, $S)", RESPONSE_STATUS_EXCEPTION, HTTP_STATUS, status, reason);
    }

    private void addLinkCall(DomainClassDescription domainClassDescription, CodeBlock.Builder code) {
        if (getAssociationFields(domainClassDescription).stream().anyMatch(AssociationField::isOwner)) {
            code.addStatement("loadLinks($L)", domainClassDescription.getClassName().toLowerCase());
        }
    }

    /**
     * Only the keys of linked entities are sent, so the rest of them is read from the database.
     */
    private void addLinkMethod(DomainClassDescription domainClassDescription, JavaTypeDeclaration serviceTypeDeclaration) {
        String entity = domainClassDescription.getClassName().toLowerCase();
        List<AssociationField> links = getAssociationFields(domainClassDescription).stream().filter(AssociationField::isOwner).toList();
        if (links.isEmpty()) {
            return;
        }
        CodeBlock.Builder code = CodeBlock.builder();
        for (AssociationField link : links) {
            String type = link.type();
            String accessor = capitalize(link.name());
            String key = capitalize(getDomainClass(type).getPrimaryKeyField().getFieldName());
            String repository = getRepositoryName(type);
            ClassName typeName = ClassName.of(getDomainClassImport(getDomainClass(type)));
            code.add("if ($L.get$L() != null) {\n", entity, accessor);
            if (link.many()) {
                // The names have a capital, so they are never the name of the parameter
                code.addStatement("\t$T<$T> found$L = new $T<>()", ClassName.of("java.util.List"), typeName, accessor, ClassName.of("java.util.ArrayList"))
                        .add("\tfor ($T given$L : $L.get$L()) {\n", typeName, type, entity, accessor)
                        .addStatement("\t\tfound$L.add(this.$L.findById(given$L.get$L()).orElseThrow(() -> new $T($T.BAD_REQUEST, $S)))",
                                accessor, repository, type, key, RESPONSE_STATUS_EXCEPTION, HTTP_STATUS, type + " not found")
                        .add("\t}\n")
                        .addStatement("\t$L.set$L(found$L)", entity, accessor, accessor);
            } else {
                code.addStatement("\t$L.set$L(this.$L.findById($L.get$L().get$L()).orElseThrow(() -> new $T($T.BAD_REQUEST, $S)))",
                        entity, accessor, repository, entity, accessor, key, RESPONSE_STATUS_EXCEPTION, HTTP_STATUS, type + " not found");
            }
            code.add("}\n");
        }
        serviceTypeDeclaration.addMethodDeclaration(JavaMethodDeclaration.method("loadLinks")
                .modifiers(PRIVATE)
                .returning("void")
                .parameters(Parameter.of(entity, getDomainClassImport(domainClassDescription)))
                .body(code.build()));
    }

    private DomainClassDescription getDomainClass(String className) {
        return this.domainClassDescriptions.stream().filter(entity -> entity.getClassName().equals(className)).findFirst().orElseThrow();
    }

    private void addDeleteByIdMethod(DomainClassDescription domainClassDescription, JavaFieldDeclaration repositoryFieldDeclaration, JavaTypeDeclaration serviceTypeDeclaration) {
        CodeBlock delete = CodeBlock.ofStatement("this.$L.deleteById(id)", repositoryFieldDeclaration.getName());
        // The database refuses to delete what another table refers to
        boolean canBeInUse = getAssociationFields(domainClassDescription).stream().anyMatch(association -> !association.isOwner());
        // At the end of the transaction it is too late to catch that
        CodeBlock flush = this.description.isTransactional() ? CodeBlock.ofStatement("\tthis.$L.flush()", repositoryFieldDeclaration.getName()) : CodeBlock.of("");
        CodeBlock code = canBeInUse ? CodeBlock.builder()
                .add("try {\n\t").add(delete).add(flush)
                .add("} catch ($T | $T ex) {\n", ClassName.of("org.springframework.dao.DataIntegrityViolationException"),
                        // For a one to one association, Hibernate finds it before the database does
                        ClassName.of("org.springframework.dao.InvalidDataAccessApiUsageException"))
                .add("\t").add(refuse("CONFLICT", domainClassDescription.getClassName() + " is still in use"))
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
        addTransaction(deleteEntityByIdMethod, false);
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
