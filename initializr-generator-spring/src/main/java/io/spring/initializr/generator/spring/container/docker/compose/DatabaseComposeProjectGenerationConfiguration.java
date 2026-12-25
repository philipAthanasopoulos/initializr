package io.spring.initializr.generator.spring.container.docker.compose;

import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.spring.initializr.generator.condition.ProjectGenerationCondition;
import io.spring.initializr.generator.io.template.MustacheTemplateRenderer;
import io.spring.initializr.generator.project.Database;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.ProjectGenerationConfiguration;
import io.spring.initializr.generator.project.contributor.ProjectContributor;
import io.spring.initializr.generator.spring.documentation.HelpDocumentCustomizer;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * A 'compose.yaml' that runs the chosen version of the database on your own computer.
 */
@ProjectGenerationConfiguration
@Conditional(DatabaseComposeProjectGenerationConfiguration.OnDatabaseCondition.class)
public class DatabaseComposeProjectGenerationConfiguration {

    // Docker reads the same variables as the project, so no password ends up in the file
    private static final String USERNAME = "${JDBC_DATABASE_USERNAME}";

    private static final String PASSWORD = "${JDBC_DATABASE_PASSWORD}";

    @Bean
    ProjectContributor databaseComposeContributor(ProjectDescription description,
            ObjectProvider<MustacheTemplateRenderer> templateRenderer) {
        MustacheTemplateRenderer renderer = templateRenderer
                .getIfAvailable(() -> new MustacheTemplateRenderer("classpath:/templates"));
        return (projectRoot) -> Files.writeString(projectRoot.resolve("compose.yaml"),
                renderer.render("compose/database.yaml", getModel(description)));
    }

    @Bean
    HelpDocumentCustomizer databaseComposeHelpDocumentCustomizer(ProjectDescription description) {
        return (document) -> document.addSection("documentation/database-compose", getModel(description));
    }

    private static Map<String, Object> getModel(ProjectDescription description) {
        Database database = Database.find(description.getRequestedDependencies().keySet());
        String version = database.getVersion(description);
        String name = Objects.requireNonNullElse(description.getArtifactId(), "").replaceAll("\\W+", "_");
        if (name.isEmpty()) {
            name = "demo";
        }
        // The free edition of Oracle got another name with version 23, and so did its first database
        boolean isXe = "21".equals(version);
        Map<String, Object> model = new HashMap<>(switch (database) {
            case POSTGRESQL -> Map.of("title", "PostgreSQL", "image", "postgres:" + version, "port", 5432,
                    "url", "postgresql://localhost:5432/" + name, "environment",
                    List.of("POSTGRES_DB=" + name, "POSTGRES_USER=" + USERNAME, "POSTGRES_PASSWORD=" + PASSWORD));
            case MYSQL -> Map.of("title", "MySQL", "image", "mysql:" + version, "port", 3306,
                    "url", "mysql://localhost:3306/" + name, "hasRoot", true, "environment",
                    List.of("MYSQL_DATABASE=" + name, "MYSQL_USER=" + USERNAME, "MYSQL_PASSWORD=" + PASSWORD,
                            "MYSQL_ROOT_PASSWORD=" + PASSWORD));
            case MARIADB -> Map.of("title", "MariaDB", "image", "mariadb:" + version, "port", 3306,
                    "url", "mariadb://localhost:3306/" + name, "hasRoot", true, "environment",
                    List.of("MARIADB_DATABASE=" + name, "MARIADB_USER=" + USERNAME, "MARIADB_PASSWORD=" + PASSWORD,
                            "MARIADB_ROOT_PASSWORD=" + PASSWORD));
            case ORACLE -> Map.of("title", "Oracle", "image", "gvenzl/oracle-" + (isXe ? "xe:" : "free:") + version,
                    "port", 1521, "url", "oracle:thin:@localhost:1521/" + (isXe ? "XEPDB1" : "FREEPDB1"), "environment",
                    List.of("APP_USER=" + USERNAME, "APP_USER_PASSWORD=" + PASSWORD, "ORACLE_PASSWORD=" + PASSWORD));
            case SQLSERVER -> Map.of("title", "SQL Server", "image", "mcr.microsoft.com/mssql/server:" + version + "-latest",
                    "port", 1433, "url",
                    "sqlserver://localhost:1433;databaseName=" + name + ";trustServerCertificate=true", "isSqlServer", true,
                    "environment", List.of("ACCEPT_EULA=Y", "MSSQL_SA_PASSWORD=" + PASSWORD));
        });
        model.put("id", database.getId());
        model.put("version", version);
        model.put("name", name);
        return model;
    }

    static class OnDatabaseCondition extends ProjectGenerationCondition {

        @Override
        protected boolean matches(ProjectDescription description, ConditionContext context, AnnotatedTypeMetadata metadata) {
            return Database.find(description.getRequestedDependencies().keySet()) != null;
        }

    }

}
