package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.CodeBlock;
import io.spring.initializr.generator.language.Parameter;
import io.spring.initializr.generator.language.java.JavaFieldDeclaration;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.Architecture;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.ProjectDescription;

import java.util.List;

import static java.lang.reflect.Modifier.FINAL;
import static java.lang.reflect.Modifier.PRIVATE;
import static java.lang.reflect.Modifier.PUBLIC;

/**
 * The code with which a class reads and changes the records of an entity: calls of its service, or without services
 * what those would do.
 */
interface EntityAccess {

    static EntityAccess of(ProjectDescription description, DomainClassDescription entity) {
        return hasServices(description) ? new ServiceAccess(description, entity) : new RepositoryAccess(description, entity);
    }

    static boolean hasServices(ProjectDescription description) {
        return description.getArchitecture() != Architecture.MVC;
    }

    /**
     * Add the fields that the code uses, and the constructor that fills them.
     * @param saves whether the class saves or updates records too
     */
    void addFields(JavaTypeDeclaration type, boolean saves);

    /**
     * Return the expression for all records.
     */
    CodeBlock findAll();

    /**
     * Return the expression for one record, which fails if it does not exist.
     */
    CodeBlock find(String id);

    /**
     * Return the statements that save a new record.
     * @param record the name of the variable with the record
     * @param result what comes before the saved record, like {@code "return "}
     */
    CodeBlock save(String record, String result);

    /**
     * Return the statements that change a record.
     * @param record the name of the variable with the new values
     * @param id the name of the variable with the key
     * @param result what comes before the saved record, like {@code "return "}
     */
    CodeBlock update(String record, String id, String result);

    /**
     * Return the statements that delete a record.
     */
    CodeBlock delete(String id);

    /**
     * Make a method that has the code a transaction, if it is the place for that.
     */
    void addTransaction(JavaMethodDeclaration method, boolean readOnly);

    /**
     * Add the methods that the code to save and update calls.
     */
    void addHelpers(JavaTypeDeclaration type);

    static void addFields(JavaTypeDeclaration type, List<JavaFieldDeclaration> fields) {
        CodeBlock.Builder code = CodeBlock.builder();
        fields.forEach(field -> {
            type.addFieldDeclaration(field);
            code.addStatement("this.$L = $L", field.getName(), field.getName());
        });
        type.addMethodDeclaration(JavaMethodDeclaration.method("")
                .modifiers(PUBLIC)
                .returning(type.getName())
                .parameters(fields.stream().map(field -> Parameter.of(field.getName(), field.getReturnType())).toArray(Parameter[]::new))
                .body(code.build()));
    }

    static JavaFieldDeclaration field(String name, String type) {
        return JavaFieldDeclaration.field(name).modifiers(PRIVATE | FINAL).returning(type);
    }

}
