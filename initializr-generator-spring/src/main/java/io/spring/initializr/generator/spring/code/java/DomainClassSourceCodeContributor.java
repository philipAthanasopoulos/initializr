package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.*;
import io.spring.initializr.generator.language.java.JavaCompilationUnit;
import io.spring.initializr.generator.language.java.JavaFieldDeclaration;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.AssociationDescription;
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

import static java.lang.reflect.Modifier.PRIVATE;
import static java.lang.reflect.Modifier.PUBLIC;
import static org.atteo.evo.inflector.English.plural;

public class DomainClassSourceCodeContributor<T extends TypeDeclaration, C extends CompilationUnit<T>, S extends SourceCode<T, C>>
        implements ProjectContributor {

    // JPA counts the changes of a record in it
    private static final FieldDescription VERSION = new FieldDescription("version", "java.lang.Long");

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
            // Without this, the two entities would be written inside each other without end
            if (!association.isOwner() && isWrittenAsJson) {
                field.annotations().add(ClassName.of("com.fasterxml.jackson.annotation.JsonIgnore"));
            }
            domainClassTypeDeclaration.addFieldDeclaration(field);
        }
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
        domainClassTypeDeclaration.annotations().add(ClassName.of("jakarta.persistence.Entity"));
        domainClassTypeDeclaration.annotations().add(ClassName.of("jakarta.persistence.Table"),
                (annotation) -> annotation.add("name", plural(domainClassDescription.getClassName().toLowerCase())));
        if (CacheContributor.isCached(this.description)) {
            domainClassTypeDeclaration.annotations().add(ClassName.of("jakarta.persistence.Cacheable"));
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
        generateUnlinkMethod(domainClassDescription, domainClassTypeDeclaration);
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
        for (FieldDescription fieldDescription : getFields(domainClassDescription)) {
            JavaFieldDeclaration fieldDeclaration = JavaFieldDeclaration
                    .field(fieldDescription.getFieldName())
                    .modifiers(PRIVATE)
                    .returning(fieldDescription.getClassType());

            if (fieldDescription == primaryKey) {
                fieldDeclaration.annotations().add(ClassName.of("jakarta.persistence.Id"));
                if (domainClassDescription.isPrimaryKeyGenerated()) {
                    // SQLite locks the whole file, so asking for a number over another connection would wait for this transaction
                    boolean isIdentity = this.description.isTransactional() && this.description.getRequestedDependencies().containsKey("sqlite")
                            && !primaryKey.getClassType().equals("java.util.UUID");
                    fieldDeclaration.annotations().add(ClassName.of("jakarta.persistence.GeneratedValue"), annotation -> {
                        if (isIdentity) annotation.set("strategy", CodeBlock.of("$T.IDENTITY", ClassName.of("jakarta.persistence.GenerationType")));
                    });
                }
            }
            if (fieldDescription == VERSION) {
                fieldDeclaration.annotations().add(ClassName.of("jakarta.persistence.Version"));
            }

            domainClassTypeDeclaration.addFieldDeclaration(fieldDeclaration);
        }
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
