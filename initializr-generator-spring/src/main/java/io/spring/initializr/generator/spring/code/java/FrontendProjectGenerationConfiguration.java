package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.buildsystem.Build;
import io.spring.initializr.generator.buildsystem.Dependency;
import io.spring.initializr.generator.buildsystem.DependencyScope;
import io.spring.initializr.generator.condition.ConditionalOnLanguage;
import io.spring.initializr.generator.condition.ProjectGenerationCondition;
import io.spring.initializr.generator.io.template.MustacheTemplateRenderer;
import io.spring.initializr.generator.language.java.JavaLanguage;
import io.spring.initializr.generator.project.CssLibrary;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.Frontend;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.ProjectGenerationConfiguration;
import io.spring.initializr.generator.spring.build.BuildCustomizer;
import io.spring.initializr.generator.spring.documentation.HelpDocumentCustomizer;
import io.spring.initializr.generator.spring.properties.ApplicationPropertiesCustomizer;
import io.spring.initializr.generator.spring.scm.git.GitIgnoreCustomizer;
import io.spring.initializr.generator.version.VersionReference;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.type.AnnotatedTypeMetadata;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Pages for the entities that ask for them.
 */
@ProjectGenerationConfiguration
@ConditionalOnLanguage(JavaLanguage.ID)
@Conditional(FrontendProjectGenerationConfiguration.OnPagesCondition.class)
public class FrontendProjectGenerationConfiguration {

    private final ProjectDescription description;

    public FrontendProjectGenerationConfiguration(ProjectDescription description) {
        this.description = description;
    }

    @Bean
    FrontendContributor frontendContributor(ObjectProvider<MustacheTemplateRenderer> templateRenderer) {
        return new FrontendContributor(this.description,
                templateRenderer.getIfAvailable(() -> new MustacheTemplateRenderer("classpath:/templates")));
    }

    @Bean
    BuildCustomizer<Build> frontendBuildCustomizer() {
        return (build) -> {
            if (isInBrowser()) {
                return;
            }
            if (!build.dependencies().has("thymeleaf")) {
                build.dependencies().add("thymeleaf", Dependency.withCoordinates("org.springframework.boot", "spring-boot-starter-thymeleaf"));
            }
            // With this one, the addresses in the pages have no versions
            build.dependencies().add("webjars-locator", Dependency.withCoordinates("org.webjars", "webjars-locator-lite").scope(DependencyScope.RUNTIME));
            build.dependencies().add("webjars-htmx", Dependency.withCoordinates("org.webjars.npm", "htmx.org")
                    .version(VersionReference.ofValue("2.0.11")).scope(DependencyScope.RUNTIME));
            if (!isTailwind()) {
                build.dependencies().add("webjars-bootstrap", Dependency.withCoordinates("org.webjars.npm", "bootstrap")
                        .version(VersionReference.ofValue("5.3.9")).scope(DependencyScope.RUNTIME));
            }
        };
    }

    @Bean
    ApplicationPropertiesCustomizer frontendApplicationPropertiesCustomizer() {
        return (properties) -> {
            if (isInBrowser()) {
                // Tells the pages why a request is refused
                properties.add("spring.mvc.problemdetails.enabled", true);
                return;
            }
            Set<String> types = this.description.getDomainClassDescriptions().stream().filter(DomainClassDescription::isGenerateFrontendController)
                    .flatMap(entity -> entity.getFields().stream()).map(FieldDescription::getClassType).collect(Collectors.toSet());
            // The way that browsers write them. The default has two digits for the year, so 1985 would become 2085
            if (types.contains("java.time.LocalDate")) {
                properties.add("spring.mvc.format.date", "iso");
            }
            if (types.contains("java.time.LocalTime")) {
                properties.add("spring.mvc.format.time", "HH:mm[:ss]");
            }
            if (types.contains("java.time.LocalDateTime")) {
                properties.add("spring.mvc.format.date-time", "yyyy-MM-dd'T'HH:mm[:ss]");
            }
        };
    }

    @Bean
    GitIgnoreCustomizer frontendGitIgnoreCustomizer() {
        return (gitIgnore) -> {
            if (isInBrowser()) {
                gitIgnore.addSectionIfAbsent("Front end").add("node_modules/", "/src/main/resources/static/");
            } else if (isTailwind()) {
                gitIgnore.addSectionIfAbsent("Front end").add("node_modules/");
            }
        };
    }

    @Bean
    HelpDocumentCustomizer frontendHelpDocumentCustomizer() {
        return (document) -> document.addSection("documentation/frontend", Map.of("inBrowser", isInBrowser(),
                "react", this.description.getFrontend() == Frontend.REACT, "tailwind", isTailwind()));
    }

    private boolean isInBrowser() {
        return this.description.getFrontend().isInBrowser();
    }

    private boolean isTailwind() {
        return this.description.getCssLibrary() == CssLibrary.TAILWIND;
    }

    static class OnPagesCondition extends ProjectGenerationCondition {

        @Override
        protected boolean matches(ProjectDescription description, ConditionContext context, AnnotatedTypeMetadata metadata) {
            return description.getDomainClassDescriptions().stream().anyMatch(DomainClassDescription::isGenerateFrontendController);
        }

    }

}
