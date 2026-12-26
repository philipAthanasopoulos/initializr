package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.ClassName;
import io.spring.initializr.generator.language.CodeBlock;
import io.spring.initializr.generator.language.Parameter;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.DtoDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.version.Version;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * What the controllers of an entity receive or return: one of its DTOs, or without those the entity itself.
 */
class Payload {

    private static final Pattern CAPITALS = Pattern.compile("^\\p{Lu}+");

    private final ProjectDescription description;
    private final DomainClassDescription entity;
    private final DtoDescription dto;

    Payload(ProjectDescription description, DomainClassDescription entity, DtoDescription dto) {
        this.description = description;
        this.entity = entity;
        this.dto = dto;
    }

    static Payload received(ProjectDescription description, DomainClassDescription entity) {
        return new Payload(description, entity, entity.getReceivedDto());
    }

    static Payload returned(ProjectDescription description, DomainClassDescription entity) {
        return new Payload(description, entity, entity.getReturnedDto());
    }

    boolean isDto() {
        return this.dto != null;
    }

    String type() {
        String className = this.entity.getClassName();
        return isDto() ? Layer.DTO.packageOf(this.description, className) + "." + this.dto.getName(className)
                : Layer.DOMAIN.typeOf(this.description, className);
    }

    /**
     * Return the name of a parameter for it.
     */
    String parameter() {
        return isDto() ? "dto" : this.entity.getClassName().toLowerCase();
    }

    /**
     * Return the fields of the entity that are in it.
     */
    List<FieldDescription> fields() {
        return this.entity.getFields().stream().filter(field -> has(field.getFieldName())).toList();
    }

    /**
     * Return the fields besides the key.
     */
    List<FieldDescription> values() {
        return fields().stream().filter(field -> field != this.entity.getPrimaryKeyField()).toList();
    }

    /**
     * Return the links in it that are saved with the entity, which are those that it owns.
     */
    List<AssociationField> links() {
        return AssociationField.of(this.entity.getClassName(), this.description.getAssotiationDescriptions()).stream()
                .filter(link -> link.isOwner() && has(link.keyParameter())).toList();
    }

    /**
     * Return what a page can show or ask for. The entity itself has no keys of what it is linked to.
     */
    List<Parameter> forPages() {
        return Stream.concat(fields().stream().map(field -> Parameter.of(field.getFieldName(), field.getClassType())),
                links().stream().filter(link -> isDto()).map(link -> parameterOf(this.description, link))).toList();
    }

    /**
     * Return the name of a field in JSON. Before Spring Boot 4, Jackson makes one like "xcoordinate" of "getXCoordinate".
     */
    String jsonNameOf(String field) {
        Version version = this.description.getPlatformVersion();
        if (isDto() || version == null || version.getMajor() >= 4) {
            return field;
        }
        return CAPITALS.matcher(StringUtils.capitalize(field)).replaceFirst(capitals -> capitals.group().toLowerCase());
    }

    private boolean has(String name) {
        return !isDto() || this.dto.getFields() == null || this.dto.getFields().contains(name);
    }

    /**
     * Return the components of the DTO.
     */
    List<Parameter> components() {
        List<Parameter> components = new ArrayList<>();
        for (FieldDescription field : fields()) {
            Parameter component = Parameter.of(field.getFieldName(), field.getClassType());
            EntityPages.annotate(this.description, this.entity, field, component.annotations());
            components.add(component);
        }
        links().forEach(link -> components.add(parameterOf(this.description, link)));
        if (this.description.getLocking() == LockingType.OPTIMISTIC) {
            // Sent back, to see whether the record has changed since
            components.add(Parameter.of("version", "java.lang.Long"));
        }
        return components;
    }

    static Parameter parameterOf(ProjectDescription description, AssociationField link) {
        String key = keyOf(description, link.type()).getClassType();
        return link.many() ? Parameter.of(link.keyParameter(), "java.util.List", List.of(key)) : Parameter.of(link.keyParameter(), key);
    }

    static FieldDescription keyOf(ProjectDescription description, String className) {
        return description.getDomainClassDescriptions().stream().filter(entity -> entity.getClassName().equals(className))
                .findFirst().orElseThrow().getPrimaryKeyField();
    }

    /**
     * Return the expression that makes what is returned from a record.
     */
    CodeBlock from(CodeBlock record) {
        return isDto() ? CodeBlock.of("$T.from($L)", ClassName.of(type()), record) : record;
    }

    CodeBlock fromAll(CodeBlock records) {
        return isDto() ? CodeBlock.of("$L.stream().map($T::from).toList()", records, ClassName.of(type())) : records;
    }

    /**
     * Return the statement that returns a record.
     */
    CodeBlock returnFrom(CodeBlock record) {
        return EntityAccess.returning(from(record));
    }

    /**
     * Return the record that was received, for the code that saves it.
     * @param verb the start of the name of a variable with the record, if it needs one
     */
    CodeBlock toRecord(String verb, EntityAccess access, CodeBlock.Builder code) {
        // With a capital in it, the name is never the one of a parameter
        return isDto() ? access.refer(toRecord(parameter()), verb + this.entity.getClassName(), code) : toRecord(parameter());
    }

    CodeBlock toRecord(String parameter) {
        return isDto() ? CodeBlock.of("$L.to$L()", parameter, this.entity.getClassName()) : CodeBlock.of("$L", parameter);
    }

    /**
     * Return the statements that make a new record of values. For linked entities it only sets the key, the rest is
     * looked up when it is saved.
     * @param record the name of the variable for the record
     * @param prefix what comes before the names of the values, like {@code "this."}
     */
    static CodeBlock toRecord(ProjectDescription description, String className, String record, List<FieldDescription> fields, List<AssociationField> links, String prefix) {
        ClassName type = ClassName.of(Layer.DOMAIN.typeOf(description, className));
        CodeBlock.Builder code = CodeBlock.builder().addStatement("$T $L = new $T()", type, record, type);
        for (FieldDescription field : fields) {
            code.addStatement("$L.set$L($L$L)", record, StringUtils.capitalize(field.getFieldName()), prefix, field.getFieldName());
        }
        for (AssociationField link : links) {
            ClassName linkedType = ClassName.of(Layer.DOMAIN.typeOf(description, link.type()));
            FieldDescription key = keyOf(description, link.type());
            String setKey = "set" + StringUtils.capitalize(key.getFieldName());
            String name = StringUtils.capitalize(link.name());
            // The names have a capital, so they are never the name of the record
            code.add("if ($L$L != null) {\n", prefix, link.keyParameter());
            if (link.many()) {
                code.addStatement("\t$T<$T> linked$L = new $T<>()", ClassName.of("java.util.List"), linkedType, name, ClassName.of("java.util.ArrayList"))
                        .add("\tfor ($T linkedId : $L$L) {\n", ClassName.of(key.getClassType()), prefix, link.keyParameter())
                        .addStatement("\t\t$T linked$L = new $T()", linkedType, link.type(), linkedType)
                        .addStatement("\t\tlinked$L.$L(linkedId)", link.type(), setKey)
                        .addStatement("\t\tlinked$L.add(linked$L)", name, link.type())
                        .add("\t}\n")
                        .addStatement("\t$L.set$L(linked$L)", record, name, name);
            } else {
                code.addStatement("\t$T linked$L = new $T()", linkedType, link.type(), linkedType)
                        .addStatement("\tlinked$L.$L($L$L)", link.type(), setKey, prefix, link.keyParameter())
                        .addStatement("\t$L.set$L(linked$L)", record, name, link.type());
            }
            code.add("}\n");
        }
        return code.addStatement("return $L", record).build();
    }

}
