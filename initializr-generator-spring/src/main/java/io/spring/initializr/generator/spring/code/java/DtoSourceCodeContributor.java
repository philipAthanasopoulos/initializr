package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.*;
import io.spring.initializr.generator.language.java.JavaCompilationUnit;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.DtoDescription;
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

import static java.lang.reflect.Modifier.PUBLIC;
import static java.lang.reflect.Modifier.STATIC;

/**
 * Writes the records that the controllers receive and return.
 */
class DtoSourceCodeContributor<T extends TypeDeclaration, C extends CompilationUnit<T>, S extends SourceCode<T, C>> implements ProjectContributor {

    private final SourceCodeWriter<S> sourceCodeWriter;
    private final Supplier<S> sourceFactory;
    private final ProjectDescription description;

    DtoSourceCodeContributor(SourceCodeWriter<S> sourceCodeWriter, Supplier<S> sourceFactory, ProjectDescription description) {
        this.sourceCodeWriter = sourceCodeWriter;
        this.sourceFactory = sourceFactory;
        this.description = description;
    }

    @Override
    public void contribute(Path projectRoot) throws IOException {
        S sourceCode = this.sourceFactory.get();
        for (DomainClassDescription entity : this.description.getDomainClassDescriptions()) {
            for (DtoDescription dto : entity.getDtos()) {
                addDto(entity, dto, sourceCode);
            }
        }
        this.sourceCodeWriter.writeTo(
                this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage()),
                sourceCode);
    }

    private void addDto(DomainClassDescription entity, DtoDescription dto, S sourceCode) {
        String className = entity.getClassName();
        String name = dto.getName(className);
        Payload payload = new Payload(this.description, entity, dto);
        JavaCompilationUnit unit = (JavaCompilationUnit) sourceCode.createCompilationUnit(Layer.DTO.packageOf(this.description, className), name);
        JavaTypeDeclaration type = unit.createTypeDeclaration(name);
        type.modifiers(PUBLIC);
        type.recordComponents(payload.components());

        String record = className.toLowerCase();
        String domainType = Layer.DOMAIN.typeOf(this.description, className);
        if (dto.getUse() != DtoDescription.Use.RECEIVED) {
            type.addMethodDeclaration(JavaMethodDeclaration.method("from")
                    .modifiers(PUBLIC | STATIC)
                    .returning(payload.type())
                    .parameters(Parameter.of(record, domainType))
                    .body(readValues(payload, name, record)));
        }
        if (dto.getUse() != DtoDescription.Use.RETURNED) {
            List<FieldDescription> fields = new ArrayList<>(payload.fields());
            if (isVersioned()) {
                fields.add(new FieldDescription("version", "java.lang.Long"));
            }
            type.addMethodDeclaration(JavaMethodDeclaration.method("to" + className)
                    .modifiers(PUBLIC)
                    .returning(domainType)
                    .body(Payload.toRecord(this.description, className, record, fields, payload.links(), "this.")));
        }
    }

    private CodeBlock readValues(Payload payload, String name, String record) {
        List<CodeBlock> values = new ArrayList<>();
        payload.fields().forEach(field -> values.add(get(record, field.getFieldName())));
        for (AssociationField link : payload.links()) {
            CodeBlock linked = get(record, link.name());
            String getKey = "get" + StringUtils.capitalize(Payload.keyOf(this.description, link.type()).getFieldName());
            values.add(link.many()
                    ? CodeBlock.of("($L != null) ? $L.stream().map($T::$L).toList() : $T.of()", linked, linked,
                            ClassName.of(Layer.DOMAIN.typeOf(this.description, link.type())), getKey, ClassName.of("java.util.List"))
                    : CodeBlock.of("($L != null) ? $L.$L() : null", linked, linked, getKey));
        }
        if (isVersioned()) {
            values.add(get(record, "version"));
        }
        CodeBlock.Builder code = CodeBlock.builder().add("return new $L(\n\t", name);
        return code.add(CodeBlock.join(values, ",\n\t")).addStatement("\n)").build();
    }

    private static CodeBlock get(String record, String field) {
        return CodeBlock.of("$L.get$L()", record, StringUtils.capitalize(field));
    }

    private boolean isVersioned() {
        return this.description.getLocking() == LockingType.OPTIMISTIC;
    }

}
