package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.ClassName;
import io.spring.initializr.generator.language.CodeBlock;
import io.spring.initializr.generator.language.Parameter;
import io.spring.initializr.generator.language.java.JavaFieldDeclaration;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.Architecture;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.ProjectDescription;

import java.util.List;
import java.util.function.UnaryOperator;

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
     * @param deletes whether the class deletes records too
     */
    void addFields(JavaTypeDeclaration type, boolean saves, boolean deletes);

    /**
     * Return the expression for all records.
     */
    CodeBlock findAll();

    /**
     * Return the expression for one record, which fails if it does not exist.
     */
    CodeBlock find(String id);

    /**
     * Return how the statements that save a record can refer to it, after giving it a variable if they do that more
     * than once.
     */
    CodeBlock refer(CodeBlock record, String variable, CodeBlock.Builder code);

    /**
     * Return the statements that save a new record.
     * @param record the variable with the record, or what {@link #refer} returns
     * @param result makes a statement of the saved record, like one that returns it
     */
    CodeBlock save(CodeBlock record, UnaryOperator<CodeBlock> result);

    /**
     * Return the statements that change a record.
     * @param record the variable with the new values, or what {@link #refer} returns
     * @param id the name of the variable with the key
     * @param result makes a statement of the saved record, like one that returns it
     */
    CodeBlock update(CodeBlock record, String id, UnaryOperator<CodeBlock> result);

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

    /**
     * Add a variable for a record, and return its name.
     */
    static CodeBlock declare(String type, String variable, CodeBlock record, CodeBlock.Builder code) {
        code.addStatement("$T $L = $L", ClassName.of(type), variable, record);
        return CodeBlock.of("$L", variable);
    }

    static CodeBlock returning(CodeBlock record) {
        return CodeBlock.ofStatement("return $L", record);
    }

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
