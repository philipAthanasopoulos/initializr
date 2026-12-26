package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.buildsystem.Build;
import io.spring.initializr.generator.buildsystem.Dependency;
import io.spring.initializr.generator.condition.ConditionalOnLanguage;
import io.spring.initializr.generator.condition.ProjectGenerationCondition;
import io.spring.initializr.generator.language.java.JavaCompilationUnit;
import io.spring.initializr.generator.language.java.JavaLanguage;
import io.spring.initializr.generator.language.java.JavaSourceCode;
import io.spring.initializr.generator.language.java.JavaSourceCodeWriter;
import io.spring.initializr.generator.language.java.JavaTypeDeclaration;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.ProjectGenerationConfiguration;
import io.spring.initializr.generator.spring.build.BuildCustomizer;
import io.spring.initializr.generator.spring.documentation.HelpDocumentCustomizer;
import io.spring.initializr.generator.spring.properties.ApplicationPropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;

import java.util.Map;

/**
 * A GraphQL API for the entities that ask for one.
 */
@ProjectGenerationConfiguration
@ConditionalOnLanguage(JavaLanguage.ID)
@Conditional(GraphQlProjectGenerationConfiguration.OnGraphQlControllerCondition.class)
public class GraphQlProjectGenerationConfiguration {

    private final ProjectDescription description;

    public GraphQlProjectGenerationConfiguration(ProjectDescription description) {
        this.description = description;
    }

    @Bean
    GraphQlControllerSourceCodeContributor<JavaTypeDeclaration, JavaCompilationUnit, JavaSourceCode> graphQlControllerSourceCodeContributor(
            JavaSourceCodeWriter javaSourceCodeWriter) {
        return new GraphQlControllerSourceCodeContributor<>(javaSourceCodeWriter, JavaSourceCode::new, this.description);
    }

    @Bean
    GraphQlContributor graphQlContributor() {
        return new GraphQlContributor(this.description);
    }

    @Bean
    BuildCustomizer<Build> graphQlBuildCustomizer() {
        return (build) -> {
            if (!build.dependencies().has("graphql")) {
                build.dependencies().add("graphql", Dependency.withCoordinates("org.springframework.boot", "spring-boot-starter-graphql"));
            }
        };
    }

    @Bean
    ApplicationPropertiesCustomizer graphQlApplicationPropertiesCustomizer() {
        return (properties) -> {
            properties.add("spring.graphql.graphiql.enabled", true);
            // Where React and Vite serve a front end while it is developed
            properties.add("spring.graphql.cors.allowed-origins", "http://localhost:3000,http://localhost:5173");
            // A query can follow the links of many records, which would ask the database for each of them
            if (!new GraphQlSchema(this.description).getEntities().stream().allMatch(DomainClassDescription::isInMongo)) {
                properties.add("spring.jpa.properties.hibernate.default_batch_fetch_size", 100);
            }
        };
    }

    @Bean
    HelpDocumentCustomizer graphQlHelpDocumentCustomizer() {
        return (document) -> {
            document.getWarnings().addItem("The GraphQL API has no login. Everyone who can reach `/graphql` can read and change your data, "
                    + "so protect it before you put the application on a network.");
            GraphQlSchema schema = new GraphQlSchema(this.description);
            DomainClassDescription entity = schema.getEntities().get(0);
            document.addSection("documentation/graphql", Map.of("list", schema.listNameOf(entity),
                    "key", entity.getPrimaryKeyField().getFieldName(), "file", GraphQlSchema.nameOf(entity),
                    "query", GraphQlContributor.toConstant("get" + StringUtils.capitalize(schema.listNameOf(entity)))));
        };
    }

    static class OnGraphQlControllerCondition extends ProjectGenerationCondition {

        @Override
        protected boolean matches(ProjectDescription description, ConditionContext context, AnnotatedTypeMetadata metadata) {
            return description.getDomainClassDescriptions().stream().anyMatch(DomainClassDescription::isGenerateGraphQlController);
        }

    }

}
