package io.spring.initializr.generator.spring.cloud;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import io.spring.initializr.generator.buildsystem.maven.MavenBuildSystem;
import io.spring.initializr.generator.condition.ProjectGenerationCondition;
import io.spring.initializr.generator.io.template.MustacheTemplateRenderer;
import io.spring.initializr.generator.project.CloudProvider;
import io.spring.initializr.generator.project.Database;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.ProjectGenerationConfiguration;
import io.spring.initializr.generator.project.contributor.ProjectContributor;
import io.spring.initializr.generator.spring.documentation.HelpDocumentCustomizer;
import io.spring.initializr.generator.spring.scm.git.GitIgnoreCustomizer;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Terraform files that set the project up in a cloud, for the projects that ask for one.
 */
@ProjectGenerationConfiguration
@Conditional(TerraformProjectGenerationConfiguration.OnCloudCondition.class)
public class TerraformProjectGenerationConfiguration {

    private static final List<String> FILES = List.of("main.tf", "app.tf", "database.tf", "variables.tf", "outputs.tf",
            "terraform.tfvars");

    // Without encryption, some of the databases refuse a connection
    private static final Map<String, Map<String, Object>> DATABASES = Map.of(
            "postgresql", Map.of("engine", "postgres", "port", 5432, "parameters", "sslmode=require"),
            "mysql", Map.of("engine", "mysql", "port", 3306, "parameters", "sslMode=REQUIRED"),
            "mariadb", Map.of("engine", "mariadb", "port", 3306, "parameters", "sslMode=trust"));

    @Bean
    ProjectContributor terraformContributor(ProjectDescription description,
            ObjectProvider<MustacheTemplateRenderer> templateRenderer) {
        MustacheTemplateRenderer renderer = templateRenderer
                .getIfAvailable(() -> new MustacheTemplateRenderer("classpath:/templates"));
        return (projectRoot) -> {
            Path directory = Files.createDirectories(projectRoot.resolve("terraform"));
            for (String file : FILES) {
                Files.writeString(directory.resolve(file), renderer.render("terraform/aws/" + file, getModel(description)));
            }
        };
    }

    @Bean
    GitIgnoreCustomizer terraformGitIgnoreCustomizer() {
        return (gitIgnore) -> gitIgnore.addSectionIfAbsent("Terraform").add(".terraform/", "*.tfstate", "*.tfstate.*");
    }

    @Bean
    HelpDocumentCustomizer terraformHelpDocumentCustomizer(ProjectDescription description) {
        return (document) -> document.addSection("documentation/terraform-aws", getModel(description));
    }

    private static Map<String, Object> getModel(ProjectDescription description) {
        Set<String> dependencies = description.getRequestedDependencies().keySet();
        Database database = Database.findSql(dependencies);
        if (database == null || !CloudProvider.AWS.getDatabases().contains(database.getId())) {
            throw new IllegalStateException("There is no database that Terraform can set up");
        }
        Map<String, Object> model = new HashMap<>(DATABASES.get(database.getId()));
        model.put("database", database.getId());
        model.put("engineVersion", database.getVersion(description));
        model.put("name", getName(description.getArtifactId()));
        model.put("redis", dependencies.contains("cache-redis"));
        model.put("caffeine", dependencies.contains("cache-caffeine") && !dependencies.contains("cache-redis"));
        model.put("maven", MavenBuildSystem.ID.equals(description.getBuildSystem().id()));
        model.put("frontend", description.getFrontend().isInBrowser() && description.getDomainClassDescriptions().stream()
                .anyMatch(DomainClassDescription::isGenerateFrontendController));
        return model;
    }

    // Everything in AWS is called like this, and the load balancer has the strictest rules
    private static String getName(String artifactId) {
        String name = Objects.requireNonNullElse(artifactId, "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        if (!name.matches("[a-z].+")) {
            name = "app-" + name;
        }
        return name.substring(0, Math.min(name.length(), 28)).replaceAll("-+", "-").replaceAll("-$", "");
    }

    static class OnCloudCondition extends ProjectGenerationCondition {

        @Override
        protected boolean matches(ProjectDescription description, ConditionContext context, AnnotatedTypeMetadata metadata) {
            return description.getCloud() != CloudProvider.NONE;
        }

    }

}
