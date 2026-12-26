package io.spring.initializr.generator.spring.container.docker.compose;

import java.nio.file.Path;
import java.util.stream.Stream;

import io.spring.initializr.generator.buildsystem.Dependency;
import io.spring.initializr.generator.buildsystem.maven.MavenBuildSystem;
import io.spring.initializr.generator.project.Database;
import io.spring.initializr.generator.project.MutableProjectDescription;
import io.spring.initializr.generator.spring.documentation.HelpDocumentProjectGenerationConfiguration;
import io.spring.initializr.generator.test.project.ProjectAssetTester;
import io.spring.initializr.generator.test.project.ProjectStructure;
import io.spring.initializr.generator.test.InitializrMetadataTestBuilder;
import io.spring.initializr.metadata.InitializrMetadata;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link DatabaseComposeProjectGenerationConfiguration}.
 */
class DatabaseComposeProjectGenerationConfigurationTests {

    @TempDir
    Path directory;

    @Test
    void projectWithoutDatabaseServerHasNoComposeFile() {
        assertThat(generate(null, "library", "sqlite")).doesNotContainFiles("compose.yaml");
    }

    @Test
    void composeFileRunsTheChosenVersion() {
        ProjectStructure project = generate("16", "my-library", "postgresql");
        assertThat(project).textFile("compose.yaml").containsExactly(
                "services:",
                "  postgresql:",
                "    image: 'postgres:16'",
                "    environment:",
                "      - 'POSTGRES_DB=my_library'",
                "      - 'POSTGRES_USER=${JDBC_DATABASE_USERNAME}'",
                "      - 'POSTGRES_PASSWORD=${JDBC_DATABASE_PASSWORD}'",
                "    ports:",
                "      - '127.0.0.1:5432:5432'");
        assertThat(project).textFile("HELP.md")
                .contains("### PostgreSQL 16", "   JDBC_DATABASE_URL=jdbc:postgresql://localhost:5432/my_library")
                .doesNotContain("{{");
    }

    @Test
    void oldOracleHasAnotherImageAndDatabase() {
        ProjectStructure project = generate("21", "library", "oracle");
        assertThat(project).textFile("compose.yaml").contains("    image: 'gvenzl/oracle-xe:21'");
        assertThat(project).textFile("HELP.md").contains("   JDBC_DATABASE_URL=jdbc:oracle:thin:@localhost:1521/XEPDB1");
    }

    @Test
    void mongodbRunsNextToAnSqlDatabase() {
        ProjectStructure project = generate(null, "my-library", "postgresql", "data-mongodb");
        assertThat(project).textFile("compose.yaml").contains("    image: 'postgres:18'", """
                  mongodb:
                    image: 'mongo:9.0'
                    environment:
                      - 'MONGO_INITDB_DATABASE=my_library'
                    ports:
                      - '127.0.0.1:27017:27017'
                """);
        assertThat(project).textFile("HELP.md").contains("### PostgreSQL 18", "### MongoDB 9.0").doesNotContain("{{");
    }

    @ParameterizedTest
    @MethodSource
    void everyVersionHasAnImage(Database database, String version) {
        ProjectStructure project = generate(version, "library", database.getId());
        assertThat(project.getProjectDirectory().resolve("compose.yaml")).content()
                .containsPattern("\n    image: '[a-z./-]+:" + version + "(-latest)?'\n");
        assertThat(project.getProjectDirectory().resolve("HELP.md")).content().contains("docker compose up -d");
    }

    static Stream<Arguments> everyVersionHasAnImage() {
        return Stream.of(Database.values())
                .flatMap((database) -> database.getVersions().stream().map((version) -> Arguments.of(database, version)));
    }

    private ProjectStructure generate(String version, String artifactId, String... databases) {
        MutableProjectDescription description = new MutableProjectDescription();
        description.setArtifactId(artifactId);
        description.setBuildSystem(new MavenBuildSystem());
        description.setDatabaseVersion(version);
        description.setMongodbVersion(version);
        for (String database : databases) {
            description.addDependency(database, Dependency.withCoordinates("com.example", database));
        }
        return new ProjectAssetTester().withIndentingWriterFactory()
                .withConfiguration(DatabaseComposeProjectGenerationConfiguration.class,
                        HelpDocumentProjectGenerationConfiguration.class)
                .withBean(InitializrMetadata.class, () -> InitializrMetadataTestBuilder.withDefaults().build())
                .withDirectory(this.directory)
                .generate(description);
    }

}
