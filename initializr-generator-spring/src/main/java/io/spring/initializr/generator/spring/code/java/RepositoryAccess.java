package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.ClassName;
import io.spring.initializr.generator.language.CodeBlock;
import io.spring.initializr.generator.language.Parameter;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.ProjectDescription;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.stream.Stream;

import static java.lang.reflect.Modifier.PRIVATE;

/**
 * Uses the repositories. This is the code of a service, or in a project without services of each controller.
 */
class RepositoryAccess implements EntityAccess {

    private static final ClassName RESPONSE_STATUS_EXCEPTION = ClassName.of("org.springframework.web.server.ResponseStatusException");
    private static final ClassName HTTP_STATUS = ClassName.of("org.springframework.http.HttpStatus");
    private static final ClassName TRANSACTIONAL = ClassName.of("org.springframework.transaction.annotation.Transactional");

    private static final String CHANGED = " was changed by someone else in the meantime";

    private final ProjectDescription description;
    private final DomainClassDescription entity;
    private final String className;
    private final String repository;
    private final List<AssociationField> associations;
    // JPA only saves an association from the side that owns it
    private final List<AssociationField> links;

    RepositoryAccess(ProjectDescription description, DomainClassDescription entity) {
        this.description = description;
        this.entity = entity;
        this.className = entity.getClassName();
        this.repository = repositoryOf(this.className);
        this.associations = AssociationField.of(this.className, description.getAssotiationDescriptions());
        this.links = this.associations.stream().filter(AssociationField::isOwner).toList();
    }

    @Override
    public void addFields(JavaTypeDeclaration type, boolean saves) {
        EntityAccess.addFields(type, Stream.concat(Stream.of(this.className), this.links.stream().filter(link -> saves).map(AssociationField::type))
                .distinct()
                .map(name -> EntityAccess.field(repositoryOf(name), Layer.REPOSITORY.typeOf(this.description, name)))
                .toList());
    }

    @Override
    public CodeBlock findAll() {
        return CodeBlock.of("$L.findAll()", this.repository);
    }

    @Override
    public CodeBlock find(String id) {
        return find("findById", id);
    }

    private CodeBlock find(String method, String id) {
        return CodeBlock.of("this.$L.$L($L).orElseThrow(() -> new $T($T.NOT_FOUND))", this.repository, method, id, RESPONSE_STATUS_EXCEPTION, HTTP_STATUS);
    }

    @Override
    public CodeBlock save(String record, String result) {
        CodeBlock.Builder code = CodeBlock.builder();
        // Without this, a record with the same key would be overwritten
        String key = this.entity.getPrimaryKeyField().getFieldName();
        if (this.entity.isPrimaryKeyGenerated()) {
            code.addStatement("$L.set$L(null)", record, StringUtils.capitalize(key));
        } else {
            code.add("if ($L.get$L() == null) {\n", record, StringUtils.capitalize(key))
                    .add("\t").add(refuse("BAD_REQUEST", "The " + key + " is missing"))
                    .add("}\n")
                    .add("if (this.$L.existsById($L.get$L())) {\n", this.repository, record, StringUtils.capitalize(key))
                    .add("\t").add(refuse("CONFLICT", this.className + " already exists"))
                    .add("}\n");
        }
        if (this.description.getLocking() == LockingType.OPTIMISTIC) {
            // JPA takes a record that has a version for one that exists
            code.addStatement("$L.setVersion(null)", record);
        }
        addLinkCall(record, code);
        return code.addStatement("$Lthis.$L.save($L)", result, this.repository, record).build();
    }

    @Override
    public CodeBlock update(String record, String id, String result) {
        return update(record, id, result, find(id));
    }

    CodeBlock update(String record, String id, String result, CodeBlock find) {
        String existing = "existing" + this.className;
        LockingType locking = this.description.getLocking();
        // With a lock before anything else, so that nothing it read before is out of date
        CodeBlock.Builder code = CodeBlock.builder().addStatement("$T $L = $L", ClassName.of(Layer.DOMAIN.typeOf(this.description, this.className)), existing,
                locking == LockingType.PESSIMISTIC ? find("findByIdForUpdate", id) : find);
        if (locking == LockingType.OPTIMISTIC) {
            code.add("if ($L.getVersion() != null && !$L.getVersion().equals($L.getVersion())) {\n", record, record, existing)
                    .add("\t").add(refuse("CONFLICT", this.className + CHANGED))
                    .add("}\n");
        }
        addLinkCall(record, code);
        Stream.concat(
                this.entity.getFields().stream().filter(field -> field != this.entity.getPrimaryKeyField()).map(FieldDescription::getFieldName),
                this.links.stream().map(AssociationField::name)
        ).map(StringUtils::capitalize).forEach(field -> code
                .add("if ($L.get$L() != null) {\n", record, field)
                .addStatement("\t$L.set$L($L.get$L())", existing, field, record, field)
                .add("}\n"));
        if (locking == LockingType.OPTIMISTIC) {
            // Flushed here, because at the end of a transaction it is too late to catch it
            return code.add("try {\n")
                    .addStatement("\t$Lthis.$L.saveAndFlush($L)", result, this.repository, existing)
                    .add("} catch ($T ex) {\n", ClassName.of("org.springframework.dao.OptimisticLockingFailureException"))
                    .add("\t").add(refuse("CONFLICT", this.className + CHANGED))
                    .add("}\n").build();
        }
        return code.addStatement("$Lthis.$L.save($L)", result, this.repository, existing).build();
    }

    @Override
    public CodeBlock delete(String id) {
        CodeBlock delete = CodeBlock.ofStatement("this.$L.deleteById($L)", this.repository, id);
        // The database refuses to delete what another table refers to
        if (this.associations.stream().allMatch(AssociationField::isOwner)) {
            return delete;
        }
        // At the end of the transaction it is too late to catch that
        CodeBlock flush = this.description.isTransactional() ? CodeBlock.ofStatement("\tthis.$L.flush()", this.repository) : CodeBlock.of("");
        return CodeBlock.builder()
                .add("try {\n\t").add(delete).add(flush)
                .add("} catch ($T | $T ex) {\n", ClassName.of("org.springframework.dao.DataIntegrityViolationException"),
                        // For a one to one association, Hibernate finds it before the database does
                        ClassName.of("org.springframework.dao.InvalidDataAccessApiUsageException"))
                .add("\t").add(refuse("CONFLICT", this.className + " is still in use"))
                .add("}\n")
                .build();
    }

    @Override
    public void addTransaction(JavaMethodDeclaration method, boolean readOnly) {
        if (this.description.isTransactional()) {
            method.annotations().add(TRANSACTIONAL, annotation -> {
                if (readOnly) annotation.set("readOnly", true);
            });
        }
    }

    /**
     * Only the keys of linked entities are sent, so the rest of them is read from the database.
     */
    @Override
    public void addHelpers(JavaTypeDeclaration type) {
        if (this.links.isEmpty()) {
            return;
        }
        String entity = this.className.toLowerCase();
        CodeBlock.Builder code = CodeBlock.builder();
        for (AssociationField link : links) {
            String linked = link.type();
            String accessor = StringUtils.capitalize(link.name());
            String key = StringUtils.capitalize(getEntity(linked).getPrimaryKeyField().getFieldName());
            String repository = repositoryOf(linked);
            ClassName typeName = ClassName.of(Layer.DOMAIN.typeOf(this.description, linked));
            code.add("if ($L.get$L() != null) {\n", entity, accessor);
            if (link.many()) {
                // The names have a capital, so they are never the name of the parameter
                code.addStatement("\t$T<$T> found$L = new $T<>()", ClassName.of("java.util.List"), typeName, accessor, ClassName.of("java.util.ArrayList"))
                        .add("\tfor ($T given$L : $L.get$L()) {\n", typeName, linked, entity, accessor)
                        .addStatement("\t\tfound$L.add(this.$L.findById(given$L.get$L()).orElseThrow(() -> new $T($T.BAD_REQUEST, $S)))",
                                accessor, repository, linked, key, RESPONSE_STATUS_EXCEPTION, HTTP_STATUS, linked + " not found")
                        .add("\t}\n")
                        .addStatement("\t$L.set$L(found$L)", entity, accessor, accessor);
            } else {
                code.addStatement("\t$L.set$L(this.$L.findById($L.get$L().get$L()).orElseThrow(() -> new $T($T.BAD_REQUEST, $S)))",
                        entity, accessor, repository, entity, accessor, key, RESPONSE_STATUS_EXCEPTION, HTTP_STATUS, linked + " not found");
            }
            code.add("}\n");
        }
        type.addMethodDeclaration(JavaMethodDeclaration.method("loadLinks")
                .modifiers(PRIVATE)
                .returning("void")
                .parameters(Parameter.of(entity, Layer.DOMAIN.typeOf(this.description, this.className)))
                .body(code.build()));
    }

    private void addLinkCall(String record, CodeBlock.Builder code) {
        if (!this.links.isEmpty()) {
            code.addStatement("loadLinks($L)", record);
        }
    }

    private DomainClassDescription getEntity(String className) {
        return this.description.getDomainClassDescriptions().stream().filter(entity -> entity.getClassName().equals(className)).findFirst().orElseThrow();
    }

    private static CodeBlock refuse(String status, String reason) {
        return CodeBlock.ofStatement("throw new $T($T.$L, $S)", RESPONSE_STATUS_EXCEPTION, HTTP_STATUS, status, reason);
    }

    private static String repositoryOf(String className) {
        return className.toLowerCase() + "Repository";
    }

}
