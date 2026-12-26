package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.CodeBlock;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.ProjectDescription;

import java.util.List;
import java.util.function.UnaryOperator;

import static org.atteo.evo.inflector.English.plural;

/**
 * Calls the methods that {@link ServiceSourceCodeContributor} writes.
 */
class ServiceAccess implements EntityAccess {

    private final String className;
    private final String service;
    private final String serviceType;

    ServiceAccess(ProjectDescription description, DomainClassDescription entity) {
        this.className = entity.getClassName();
        this.service = this.className.toLowerCase() + "Service";
        this.serviceType = Layer.SERVICE.typeOf(description, this.className);
    }

    @Override
    public void addFields(JavaTypeDeclaration type, boolean saves, boolean deletes) {
        EntityAccess.addFields(type, List.of(EntityAccess.field(this.service, this.serviceType)));
    }

    @Override
    public CodeBlock findAll() {
        return CodeBlock.of("$L.getAll$L()", this.service, plural(this.className));
    }

    @Override
    public CodeBlock find(String id) {
        return CodeBlock.of("$L.get$LById($L)", this.service, this.className, id);
    }

    @Override
    public CodeBlock refer(CodeBlock record, String variable, CodeBlock.Builder code) {
        return record;
    }

    @Override
    public CodeBlock save(CodeBlock record, UnaryOperator<CodeBlock> result) {
        return result.apply(CodeBlock.of("$L.save$L($L)", this.service, this.className, record));
    }

    @Override
    public CodeBlock update(CodeBlock record, String id, UnaryOperator<CodeBlock> result) {
        return result.apply(CodeBlock.of("$L.update$L($L, $L)", this.service, this.className, record, id));
    }

    @Override
    public CodeBlock delete(String id) {
        return CodeBlock.ofStatement("$L.delete$LById($L)", this.service, this.className, id);
    }

    @Override
    public void addTransaction(JavaMethodDeclaration method, boolean readOnly) {
        // The methods of the service are transactions
    }

    @Override
    public void addHelpers(JavaTypeDeclaration type) {
        // The service has them
    }

}
