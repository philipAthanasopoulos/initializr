package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.*;
import io.spring.initializr.generator.language.java.JavaCompilationUnit;
import io.spring.initializr.generator.language.java.JavaFieldDeclaration;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.AssociationDescription;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.IdStrategy;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.contributor.ProjectContributor;
import org.atteo.evo.inflector.English;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import static java.lang.reflect.Modifier.PRIVATE;
import static java.lang.reflect.Modifier.PUBLIC;
import static org.atteo.evo.inflector.English.plural;

public class DomainClassSourceCodeContributor<T extends TypeDeclaration, C extends CompilationUnit<T>, S extends SourceCode<T, C>>
        implements ProjectContributor {

    private static final String MONGO = "org.springframework.data.mongodb.core.mapping.";
    // The changes of a record are counted in it
    private static final FieldDescription VERSION = new FieldDescription("version", "java.lang.Long");
    // PostgreSQL or Oracle has another use for them, but Hibernate does not know it and would write them without quotes
    private static final Set<String> SQL_WORDS = Set.of("asc", "desc", "modify", "option", "raw", "rename", "resource", "rowid", "rownum",
            "session", "share", "size", "successful", "synonym", "sysdate", "uid", "validate", "view");

    private List<DomainClassDescription> domainClassDescriptions = new ArrayList<>();
    private final SourceCodeWriter<S> sourceCodeWriter;
    private final Supplier<S> sourceFactory;
    private final ProjectDescription description;


    public DomainClassSourceCodeContributor(SourceCodeWriter<S> sourceCodeWriter, Supplier<S> sourceFactory, ProjectDescription description) {
        this.sourceCodeWriter = sourceCodeWriter;
        this.sourceFactory = sourceFactory;
        this.description = description;
        this.domainClassDescriptions = description.getDomainClassDescriptions();
    }

    @Override
    public void contribute(Path projectRoot) throws IOException {
        S sourceCode = this.sourceFactory.get();

        List<String> classNames = domainClassDescriptions.stream().map(DomainClassDescription::getClassName).toList();
        for (AssociationDescription association : this.description.getAssotiationDescriptions()) {
            if (!classNames.contains(association.getFirstClassName()) || !classNames.contains(association.getSecondClassName())) {
                throw new IllegalArgumentException("Compilation unit not found");
            }
        }

        for (DomainClassDescription domainClassDescription : domainClassDescriptions) {
            generateDomainClasses(domainClassDescription, sourceCode);
        }

        this.sourceCodeWriter.writeTo(
                this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage()),
                sourceCode
        );
    }

    private void generateAssociationFields(DomainClassDescription domainClassDescription, JavaTypeDeclaration domainClassTypeDeclaration) {
        // Only then is Jackson there
        boolean isWrittenAsJson = this.domainClassDescriptions.stream().anyMatch(DomainClassDescription::isGenerateRestController)
                || this.description.getRequestedDependencies().containsKey("spring-ai-mcp-server");
        for (AssociationField association : getAssociationFields(domainClassDescription)) {
            JavaFieldDeclaration.Builder builder = JavaFieldDeclaration.field(association.name()).modifiers(PRIVATE);
            JavaFieldDeclaration field = association.many()
                    ? builder.returnGenerics(typeOf(association)).returning("java.util.List")
                    : builder.returning(typeOf(association));
            if (domainClassDescription.isInMongo()) {
                annotateReference(association, field);
            } else {
                annotateRelation(association, field);
            }
            // Without this, the two entities would be written inside each other without end
            if (!association.isOwner() && isWrittenAsJson) {
                field.annotations().add(ClassName.of("com.fasterxml.jackson.annotation.JsonIgnore"));
            }
            domainClassTypeDeclaration.addFieldDeclaration(field);
        }
    }

    private void annotateRelation(AssociationField association, JavaFieldDeclaration field) {
        field.annotations().add(ClassName.of("jakarta.persistence." + association.relation()), annotation -> {
            if (!association.isOwner()) annotation.set("mappedBy", association.mappedBy());
        });
        if (association.isOwner() && !association.many()) {
            field.annotations().add(ClassName.of("jakarta.persistence.JoinColumn"), annotation -> annotation.set("name", association.joinColumn()));
        }
        // The other side is not told about new records, so there the cache would be wrong
        if (association.isOwner() && association.many() && CacheContributor.isCached(this.description)) {
            field.annotations().add(ClassName.of("org.hibernate.annotations.Cache"), annotation ->
                    annotation.set("usage", CodeBlock.of("$T.READ_WRITE", ClassName.of("org.hibernate.annotations.CacheConcurrencyStrategy"))));
        }
    }

    /**
     * MongoDB only has the keys of the owning side. The other side asks who has its own key.
     */
    private void annotateReference(AssociationField association, JavaFieldDeclaration field) {
        ClassName reference = ClassName.of(MONGO + "DocumentReference");
        if (association.isOwner()) {
            if (association.relation().equals("OneToOne")) {
                annotateUnique(field);
            }
            field.annotations().add(reference);
        } else {
            field.annotations().add(ClassName.of("org.springframework.data.annotation.ReadOnlyProperty"));
            field.annotations().add(reference, annotation -> annotation
                    .set("lookup", "{ '" + association.mappedBy() + "' : ?#{#self._id} }")
                    .set("lazy", true));
        }
    }

    // Any number of records can be without a value, like in SQL
    private void annotateUnique(JavaFieldDeclaration field) {
        field.annotations().add(ClassName.of("org.springframework.data.mongodb.core.index.Indexed"),
                annotation -> annotation.set("unique", true).set("sparse", true));
    }

    private List<FieldDescription> getFields(DomainClassDescription domainClassDescription) {
        List<FieldDescription> fields = new ArrayList<>(domainClassDescription.getFields());
        if (this.description.getLocking() == LockingType.OPTIMISTIC) {
            fields.add(VERSION);
        }
        return fields;
    }

    private List<AssociationField> getAssociationFields(DomainClassDescription domainClassDescription) {
        return AssociationField.of(domainClassDescription.getClassName(), this.description.getAssotiationDescriptions());
    }

    // The entity at the other end can be in another package
    private String typeOf(AssociationField association) {
        return Layer.DOMAIN.typeOf(this.description, association.type());
    }

    private void generateDomainClasses(DomainClassDescription domainClassDescription, S sourceCode) {
        JavaCompilationUnit domainClassCompilationUnit = (JavaCompilationUnit) sourceCode.createCompilationUnit(Layer.DOMAIN.packageOf(this.description, domainClassDescription.getClassName()), domainClassDescription.getClassName());
        JavaTypeDeclaration domainClassTypeDeclaration = domainClassCompilationUnit.createTypeDeclaration(domainClassDescription.getClassName());
        domainClassTypeDeclaration.modifiers(PUBLIC);
        String table = plural(domainClassDescription.getClassName().toLowerCase());
        if (domainClassDescription.isInMongo()) {
            domainClassTypeDeclaration.annotations().add(ClassName.of(MONGO + "Document"), (annotation) -> annotation.add("value", table));
        } else {
            domainClassTypeDeclaration.annotations().add(ClassName.of("jakarta.persistence.Entity"));
            domainClassTypeDeclaration.annotations().add(ClassName.of("jakarta.persistence.Table"), (annotation) -> annotation.add("name", table));
            if (CacheContributor.isCached(this.description)) {
                domainClassTypeDeclaration.annotations().add(ClassName.of("jakarta.persistence.Cacheable"));
            }
        }

        generateFields(domainClassDescription, domainClassTypeDeclaration);
        generateAssociationFields(domainClassDescription, domainClassTypeDeclaration);

        if (domainClassDescription.isUseLombok()) {
            // Not @Data, because its methods follow the associations in circles
            domainClassTypeDeclaration.annotations().add(ClassName.of("lombok.Getter"));
            domainClassTypeDeclaration.annotations().add(ClassName.of("lombok.Setter"));
            String[] associations = getAssociationFields(domainClassDescription).stream().map(AssociationField::name).toArray(String[]::new);
            domainClassTypeDeclaration.annotations().add(ClassName.of("lombok.ToString"), annotation -> {
                if (associations.length > 0) annotation.set("exclude", (Object[]) associations);
            });
        } else {
            generateNoArgsConstructor(domainClassTypeDeclaration);
            generateGetters(domainClassDescription, domainClassTypeDeclaration);
            generateSetters(domainClassDescription, domainClassTypeDeclaration);
        }
        if (!domainClassDescription.isInMongo()) {
            generateUnlinkMethod(domainClassDescription, domainClassTypeDeclaration);
        }
    }

    /**
     * Hibernate refuses to delete one of two entities as long as the other one has it in its field.
     */
    private void generateUnlinkMethod(DomainClassDescription domainClassDescription, JavaTypeDeclaration domainClassTypeDeclaration) {
        List<AssociationField> associations = getAssociationFields(domainClassDescription).stream()
                .filter(association -> association.isOwner() && association.relation().equals("OneToOne")).toList();
        if (associations.isEmpty()) {
            return;
        }
        CodeBlock.Builder code = CodeBlock.builder();
        for (AssociationField association : associations) {
            code.add("if (this.$L != null) {\n", association.name())
                    .addStatement("\tthis.$L.set$L(null)", association.name(), domainClassDescription.getClassName())
                    .add("}\n");
        }
        JavaMethodDeclaration method = JavaMethodDeclaration.method("unlink").returning("void").body(code.build());
        method.annotations().add(ClassName.of("jakarta.persistence.PreRemove"));
        domainClassTypeDeclaration.addMethodDeclaration(method);
    }

    private void generateNoArgsConstructor(JavaTypeDeclaration domainClassTypeDeclaration) {
        JavaMethodDeclaration noArgsConstructor = JavaMethodDeclaration
                .method("")
                .modifiers(PUBLIC)
                .returning(domainClassTypeDeclaration.getName())
                .body(CodeBlock.of(""));
        domainClassTypeDeclaration.addMethodDeclaration(noArgsConstructor);
    }

    private void generateSetters(DomainClassDescription domainClassDescription, JavaTypeDeclaration domainClassTypeDeclaration) {
        for (FieldDescription field : getFields(domainClassDescription)) {
            CodeBlock code = CodeBlock.ofStatement("this.$L = $L", field.getFieldName(), field.getFieldName());
            JavaMethodDeclaration fieldSetter = JavaMethodDeclaration
                    .method("set" + capitalize(field.getFieldName()))
                    .modifiers(PUBLIC)
                    .returning("void")
                    .parameters(Parameter.of(field.getFieldName(), field.getClassType()))
                    .body(code);
            domainClassTypeDeclaration.addMethodDeclaration(fieldSetter);
        }
    }

    private void generateGetters(DomainClassDescription domainClassDescription, JavaTypeDeclaration domainClassTypeDeclaration) {
        for (FieldDescription field : getFields(domainClassDescription)) {
            CodeBlock code = CodeBlock.ofStatement("return this.$L", field.getFieldName());
            JavaMethodDeclaration fieldGetter = JavaMethodDeclaration
                    .method("get" + capitalize(field.getFieldName()))
                    .modifiers(PUBLIC)
                    .returning(field.getClassType())
                    .body(code);
            domainClassTypeDeclaration.addMethodDeclaration(fieldGetter);
        }

        for (AssociationField association : getAssociationFields(domainClassDescription)) {
            String name = association.name();
            JavaMethodDeclaration.Builder getter = JavaMethodDeclaration.method("get" + capitalize(name)).modifiers(PUBLIC);
            if (association.many()) {
                getter.returning("java.util.List").returnGenerics(typeOf(association));
            } else {
                getter.returning(typeOf(association));
            }
            domainClassTypeDeclaration.addMethodDeclaration(getter.body(CodeBlock.ofStatement("return this.$L", name)));

            JavaMethodDeclaration setter = JavaMethodDeclaration
                    .method("set" + capitalize(name))
                    .modifiers(PUBLIC)
                    .returning("void")
                    .parameters(association.many()
                            ? Parameter.of(name, "java.util.List", List.of(typeOf(association)))
                            : Parameter.of(name, typeOf(association)))
                    .body(CodeBlock.ofStatement("this.$L = $L", name, name));
            domainClassTypeDeclaration.addMethodDeclaration(setter);
        }
    }

    private void generateFields(DomainClassDescription domainClassDescription, JavaTypeDeclaration domainClassTypeDeclaration) {
        FieldDescription primaryKey = domainClassDescription.getPrimaryKeyField();
        List<FieldDescription> uniqueFields = domainClassDescription.getUniqueFields();
        String annotations = domainClassDescription.isInMongo() ? "org.springframework.data.annotation." : "jakarta.persistence.";
        for (FieldDescription fieldDescription : getFields(domainClassDescription)) {
            JavaFieldDeclaration fieldDeclaration = JavaFieldDeclaration
                    .field(fieldDescription.getFieldName())
                    .modifiers(PRIVATE)
                    .returning(fieldDescription.getClassType());

            if (fieldDescription == primaryKey) {
                fieldDeclaration.annotations().add(ClassName.of(annotations + "Id"));
                if (domainClassDescription.isPrimaryKeyGenerated() && !domainClassDescription.isInMongo()) {
                    IdStrategy strategy = getIdStrategy(primaryKey.getClassType());
                    fieldDeclaration.annotations().add(ClassName.of("jakarta.persistence.GeneratedValue"), annotation -> {
                        if (strategy != IdStrategy.AUTO) annotation.set("strategy", CodeBlock.of("$T.$L", ClassName.of("jakarta.persistence.GenerationType"), strategy));
                    });
                }
            }
            if (fieldDescription == VERSION) {
                fieldDeclaration.annotations().add(ClassName.of(annotations + "Version"));
            }
            boolean isUnique = uniqueFields.contains(fieldDescription);
            boolean isQuoted = SQL_WORDS.contains(fieldDescription.getFieldName());
            if (domainClassDescription.isInMongo()) {
                if (isUnique) annotateUnique(fieldDeclaration);
            } else if (isUnique || isQuoted) {
                fieldDeclaration.annotations().add(ClassName.of("jakarta.persistence.Column"), annotation -> {
                    if (isQuoted) annotation.set("name", "`" + fieldDescription.getFieldName() + "`");
                    if (isUnique) annotation.set("unique", true);
                });
            }

            EntityPages.annotate(this.description, domainClassDescription, fieldDescription, fieldDeclaration.annotations());

            domainClassTypeDeclaration.addFieldDeclaration(fieldDeclaration);
        }
    }

    private IdStrategy getIdStrategy(String keyType) {
        if (keyType.equals("java.util.UUID")) {
            return IdStrategy.AUTO;
        }
        // SQLite locks the whole file, so asking for a number over another connection would wait for this transaction
        if (this.description.isTransactional() && this.description.getRequestedDependencies().containsKey("sqlite")) {
            return IdStrategy.IDENTITY;
        }
        // Most databases have no columns for such large numbers that count up themselves
        if (this.description.getIdStrategy() == IdStrategy.IDENTITY && keyType.equals("java.math.BigInteger")) {
            return IdStrategy.AUTO;
        }
        return this.description.getIdStrategy();
    }

    private String capitalize(String word) {
        return word.substring(0, 1).toUpperCase() + word.substring(1);
    }

    @Override
    public int getOrder() {
        return ProjectContributor.super.getOrder();
    }

    public List<DomainClassDescription> getDomainClassDescriptions() {
        return domainClassDescriptions;
    }

    public void setDomainClassDescriptions(List<DomainClassDescription> domainClassDescriptions) {
        this.domainClassDescriptions = domainClassDescriptions;
    }
}
