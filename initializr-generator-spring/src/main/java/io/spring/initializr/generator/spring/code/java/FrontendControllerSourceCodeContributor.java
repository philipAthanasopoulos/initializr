package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.*;
import io.spring.initializr.generator.language.java.JavaCompilationUnit;
import io.spring.initializr.generator.language.java.JavaMethodDeclaration;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.contributor.ProjectContributor;
import org.atteo.evo.inflector.English;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static java.lang.reflect.Modifier.*;
import static org.atteo.evo.inflector.English.plural;

public class FrontendControllerSourceCodeContributor<T extends TypeDeclaration, C extends CompilationUnit<T>, S extends SourceCode<T, C>> implements ProjectContributor {

    private List<DomainClassDescription> domainClassDescriptions = new ArrayList<>();
    private final SourceCodeWriter<S> sourceCodeWriter;
    private final Supplier<S> sourceFactory;
    private final ProjectDescription description;

    public FrontendControllerSourceCodeContributor(SourceCodeWriter<S> sourceCodeWriter, Supplier<S> sourceFactory, ProjectDescription description) {
        this.sourceCodeWriter = sourceCodeWriter;
        this.sourceFactory = sourceFactory;
        this.description = description;
        this.domainClassDescriptions = description.getDomainClassDescriptions();
    }

    @Override
    public void contribute(Path projectRoot) throws IOException {
        S sourceCode = this.sourceFactory.get();

        for (DomainClassDescription domainClassDescription : domainClassDescriptions) {
            if (domainClassDescription.isGenerateFrontendController() && !this.description.getFrontend().isInBrowser())
                generateControllerClasses(domainClassDescription, sourceCode);
        }

        this.sourceCodeWriter.writeTo(
                this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage()),
                sourceCode);
    }

    private void generateControllerClasses(DomainClassDescription domainClassDescription, S sourceCode) {
        String domainClassName = domainClassDescription.getClassName();

        JavaCompilationUnit controllerCompilationUnit = (JavaCompilationUnit) sourceCode
                .createCompilationUnit(Layer.WEB_CONTROLLER.packageOf(this.description, domainClassName), domainClassDescription.getClassName() + "WebController");
        JavaTypeDeclaration controllerTypeDeclaration = controllerCompilationUnit.createTypeDeclaration(domainClassDescription.getClassName() + "WebController");
        controllerTypeDeclaration.modifiers(PUBLIC);
        controllerTypeDeclaration.annotations().add(ClassName.of("org.springframework.stereotype.Controller"));
        controllerTypeDeclaration.annotations().add(ClassName.of("org.springframework.web.bind.annotation.RequestMapping"),
                (annotation) -> annotation.add("value", "/" + plural(domainClassName.toLowerCase())));

        EntityAccess access = EntityAccess.of(this.description, domainClassDescription);
        Payload received = Payload.received(this.description, domainClassDescription);
        Payload returned = Payload.returned(this.description, domainClassDescription);
        access.addFields(controllerTypeDeclaration, true, true);
        addListMethod(controllerTypeDeclaration, access, returned, domainClassName);
        addAddMethod(controllerTypeDeclaration, received, domainClassName);
        addCreateMethod(controllerTypeDeclaration, access, received, domainClassDescription);
        addViewMethod(controllerTypeDeclaration, access, returned, domainClassDescription);
        addEditMethod(controllerTypeDeclaration, access, returned, domainClassDescription);
        addEditSubmitMethod(controllerTypeDeclaration, access, received, domainClassDescription);
        addDeleteMethod(controllerTypeDeclaration, access, domainClassDescription);
        access.addHelpers(controllerTypeDeclaration);
    }

    private void addCreateMethod(JavaTypeDeclaration controllerTypeDeclaration, EntityAccess access, Payload received, DomainClassDescription domainClassDescription) {
        String domainClassName = domainClassDescription.getClassName();

        CodeBlock.Builder code = CodeBlock.builder();
        code.add(access.save(received.toRecord("new", access, code), FrontendControllerSourceCodeContributor::asStatement))
                .addStatement("return $S", "redirect:/" + plural(domainClassName.toLowerCase()));
        JavaMethodDeclaration createMethod = JavaMethodDeclaration
                .method("create")
                .modifiers(PUBLIC)
                .parameters(
                        Parameter.builder(received.parameter())
                                .type(received.type())
                                .annotate(ClassName.of("org.springframework.web.bind.annotation.ModelAttribute"),
                                        (annotation) -> annotation.add("value", EntityPages.modelOf(domainClassName)))
                                .build()
                )

                .returning("java.lang.String")
                .body(code.build());

        createMethod.annotations().add(ClassName.of("org.springframework.web.bind.annotation.PostMapping"),
                (annotation) -> annotation.add("value", "/add"));
        access.addTransaction(createMethod, false);
        controllerTypeDeclaration.addMethodDeclaration(createMethod);

    }

    private static CodeBlock asStatement(CodeBlock record) {
        return CodeBlock.ofStatement("$L", record);
    }

    private void addAddMethod(JavaTypeDeclaration controllerTypeDeclaration, Payload received, String domainClassName) {
        CodeBlock code = CodeBlock.builder()
                .addStatement("return $S", domainClassName.toLowerCase() + "/add")
                .build();

        JavaMethodDeclaration listMethod = JavaMethodDeclaration
                .method("add")
                .modifiers(PUBLIC)
                .parameters(
                        Parameter.builder(received.parameter())
                                .type(received.type())
                                .annotate(ClassName.of("org.springframework.web.bind.annotation.ModelAttribute"),
                                        (annotation) -> annotation.add("value", EntityPages.modelOf(domainClassName)))
                                .build()
                )
                .returning("java.lang.String")
                .body(code);

        listMethod.annotations().add(ClassName.of("org.springframework.web.bind.annotation.GetMapping"),
                (annotation) -> annotation.add("value", "/add"));
        controllerTypeDeclaration.addMethodDeclaration(listMethod);
    }

    private void addListMethod(JavaTypeDeclaration controllerTypeDeclaration, EntityAccess access, Payload returned, String domainClassName) {
        CodeBlock code = CodeBlock.builder()
                .addStatement("model.addAttribute($S, $L)", plural(domainClassName.toLowerCase()), returned.fromAll(access.findAll()))
                .addStatement("return $S", domainClassName.toLowerCase() + "/list")
                .build();

        JavaMethodDeclaration listMethod = JavaMethodDeclaration
                .method("list")
                .modifiers(PUBLIC)
                .parameters(
                        Parameter.of("model", "org.springframework.ui.Model")
                )
                .returning("java.lang.String")
                .body(code);

        listMethod.annotations().add(ClassName.of("org.springframework.web.bind.annotation.GetMapping"));
        access.addTransaction(listMethod, true);
        controllerTypeDeclaration.addMethodDeclaration(listMethod);
    }

    private void addEditMethod(JavaTypeDeclaration controllerTypeDeclaration, EntityAccess access, Payload returned, DomainClassDescription domainClassDescription) {
        String domainClassName = domainClassDescription.getClassName();

        CodeBlock code = CodeBlock.builder()
                .addStatement("model.addAttribute($S, $L)", EntityPages.modelOf(domainClassName), returned.from(access.find("id")))
                .addStatement("return $S", domainClassName.toLowerCase() + "/edit")
                .build();

        JavaMethodDeclaration listMethod = JavaMethodDeclaration
                .method("edit")
                .modifiers(PUBLIC)
                .parameters(
                        Parameter.of("model", "org.springframework.ui.Model"),
                        Parameter.builder("id")
                                .type(domainClassDescription.getPrimaryKeyField().getClassType())
                                .annotate(ClassName.of("org.springframework.web.bind.annotation.PathVariable"))
                                .build()

                )
                .returning("java.lang.String")
                .body(code);

        listMethod.annotations().add(ClassName.of("org.springframework.web.bind.annotation.GetMapping"),
                (annotation) -> annotation.add("value", "/edit/{id}"));
        access.addTransaction(listMethod, true);
        controllerTypeDeclaration.addMethodDeclaration(listMethod);
    }

    private void addEditSubmitMethod(JavaTypeDeclaration controllerTypeDeclaration, EntityAccess access, Payload received, DomainClassDescription domainClassDescription) {
        String domainClassName = domainClassDescription.getClassName();

        CodeBlock.Builder code = CodeBlock.builder();
        code.add(access.update(received.toRecord("changed", access, code), "id", FrontendControllerSourceCodeContributor::asStatement))
                .addStatement("return $S", "redirect:/" + plural(domainClassName.toLowerCase()));
        JavaMethodDeclaration createMethod = JavaMethodDeclaration
                .method("submitEdit")
                .modifiers(PUBLIC)
                .parameters(
                        Parameter.builder(received.parameter())
                                .type(received.type())
                                .annotate(ClassName.of("org.springframework.web.bind.annotation.ModelAttribute"),
                                        (annotation) -> annotation.add("value", EntityPages.modelOf(domainClassName)))
                                .build(),
                        Parameter.builder("id")
                                .type(domainClassDescription.getPrimaryKeyField().getClassType())
                                .annotate(ClassName.of("org.springframework.web.bind.annotation.PathVariable"))
                                .build()
                )

                .returning("java.lang.String")
                .body(code.build());

        createMethod.annotations().add(ClassName.of("org.springframework.web.bind.annotation.PostMapping"),
                (annotation) -> annotation.add("value", "/edit/{id}"));
        access.addTransaction(createMethod, false);
        controllerTypeDeclaration.addMethodDeclaration(createMethod);

    }


    private void addViewMethod(JavaTypeDeclaration controllerTypeDeclaration, EntityAccess access, Payload returned, DomainClassDescription domainClassDescription) {
        String domainClassName = domainClassDescription.getClassName();

        CodeBlock code = CodeBlock.builder()
                .addStatement("model.addAttribute($S, $L)", EntityPages.modelOf(domainClassName), returned.from(access.find("id")))
                .addStatement("return $S", domainClassName.toLowerCase() + "/view")
                .build();

        JavaMethodDeclaration listMethod = JavaMethodDeclaration
                .method("view")
                .modifiers(PUBLIC)
                .parameters(
                        Parameter.of("model", "org.springframework.ui.Model"),
                        Parameter.builder("id")
                                .type(domainClassDescription.getPrimaryKeyField().getClassType())
                                .annotate(ClassName.of("org.springframework.web.bind.annotation.PathVariable"))
                                .build()

                )
                .returning("java.lang.String")
                .body(code);

        listMethod.annotations().add(ClassName.of("org.springframework.web.bind.annotation.GetMapping"),
                (annotation) -> annotation.add("value", "/{id}"));
        access.addTransaction(listMethod, true);
        controllerTypeDeclaration.addMethodDeclaration(listMethod);
    }

    private void addDeleteMethod(JavaTypeDeclaration controllerTypeDeclaration, EntityAccess access, DomainClassDescription domainClassDescription) {
        String domainClassName = domainClassDescription.getClassName();

        CodeBlock code = CodeBlock.builder()
                .add(access.delete("id"))
                .addStatement("return $S", "redirect:/" + plural(domainClassName.toLowerCase()))
                .build();

        JavaMethodDeclaration listMethod = JavaMethodDeclaration
                .method("delete")
                .modifiers(PUBLIC)
                .parameters(
                        Parameter.of("model", "org.springframework.ui.Model"),
                        Parameter.builder("id")
                                .type(domainClassDescription.getPrimaryKeyField().getClassType())
                                .annotate(ClassName.of("org.springframework.web.bind.annotation.PathVariable"))
                                .build()
                )
                .returning("java.lang.String")
                .body(code);

        listMethod.annotations().add(ClassName.of("org.springframework.web.bind.annotation.PostMapping"),
                (annotation) -> annotation.add("value", "/delete/{id}"));
        access.addTransaction(listMethod, false);
        controllerTypeDeclaration.addMethodDeclaration(listMethod);
    }

    @Override
    public int getOrder() {
        return ProjectContributor.super.getOrder();
    }
}
