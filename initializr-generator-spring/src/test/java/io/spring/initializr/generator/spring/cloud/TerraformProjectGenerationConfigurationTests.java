package io.spring.initializr.generator.spring.cloud;

import java.nio.file.Path;
import java.util.List;

import io.spring.initializr.generator.buildsystem.BuildSystem;
import io.spring.initializr.generator.buildsystem.Dependency;
import io.spring.initializr.generator.buildsystem.gradle.GradleBuildSystem;
import io.spring.initializr.generator.buildsystem.maven.MavenBuildSystem;
import io.spring.initializr.generator.project.CloudProvider;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.Frontend;
import io.spring.initializr.generator.project.MutableProjectDescription;
import io.spring.initializr.generator.spring.scm.git.GitProjectGenerationConfiguration;
import io.spring.initializr.generator.test.project.ProjectAssetTester;
import io.spring.initializr.generator.test.project.ProjectStructure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link TerraformProjectGenerationConfiguration}.
 */
class TerraformProjectGenerationConfigurationTests {

    @TempDir
    Path directory;

    @Test
    void projectWithoutCloudHasNoTerraform() {
        ProjectStructure project = generate(CloudProvider.NONE, "library", new MavenBuildSystem(), "postgresql");
        assertThat(project).doesNotContainDirectories("terraform");
        assertThat(project).textFile(".gitignore").doesNotContain("tfstate");
    }

    @Test
    void terraformSetsUpTheDatabaseAndRedis() {
        ProjectStructure project = generate(CloudProvider.AWS, "library", new MavenBuildSystem(), "mysql", "cache-redis");
        assertThat(project).containsFiles("terraform/main.tf", "terraform/variables.tf", "terraform/terraform.tfvars");
        assertThat(project).textFile("terraform/database.tf").contains("= \"mysql\"", "aws_elasticache_replication_group");
        assertThat(project).textFile("terraform/app.tf").contains("\"jdbc:mysql://${aws_db_instance.main.endpoint}/", "REDIS_URL");
        assertThat(project).textFile("terraform/outputs.tf").contains("./mvnw spring-boot:build-image").doesNotContain("gradlew");
        assertThat(project).textFile(".gitignore").contains("*.tfstate");
    }

    @Test
    void terraformLeavesOutWhatTheProjectDoesNotUse() {
        ProjectStructure project = generate(CloudProvider.AWS, "library", new GradleBuildSystem(), "postgresql", "cache-caffeine");
        for (String file : new String[] { "main.tf", "app.tf", "database.tf" }) {
            assertThat(project).textFile("terraform/" + file).doesNotContain("6379", "elasticache", "{{");
        }
        assertThat(project).textFile("terraform/variables.tf").contains("choose Redis for more than one");
        assertThat(project).textFile("terraform/outputs.tf").contains("./gradlew bootBuildImage").doesNotContain("mvnw");
    }

    @Test
    void terraformSetsUpTheChosenVersion() {
        MutableProjectDescription description = new MutableProjectDescription();
        description.setDatabaseVersion("16");
        assertThat(generate(description, CloudProvider.AWS, "library", new MavenBuildSystem(), "postgresql"))
                .textFile("terraform/database.tf").contains("  engine_version         = \"16\"");
    }

    @Test
    void deployCommandsBuildTheFrontEndFirst() {
        DomainClassDescription book = new DomainClassDescription("Book", List.of(new FieldDescription("id", "java.lang.Long")), true, true, false);
        String build = "(cd frontend && npm install && npm run build)";
        for (Frontend frontend : Frontend.values()) {
            MutableProjectDescription description = new MutableProjectDescription();
            description.setFrontend(frontend);
            description.setDomainClassDescriptions(List.of(book));
            assertThat(generate(description, CloudProvider.AWS, "library", new MavenBuildSystem(), "postgresql").getProjectDirectory()
                    .resolve("terraform/outputs.tf")).content().satisfies(outputs -> assertThat(outputs.contains(build)).isEqualTo(frontend.isInBrowser()));
        }
        assertThat(generate(CloudProvider.AWS, "library", new MavenBuildSystem(), "postgresql")).textFile("terraform/outputs.tf").doesNotContain("npm");
    }

    @ParameterizedTest
    @CsvSource({ "library,library", "My_Shop.API,my-shop-api", "2fast,app-2fast", "x,app-x", "日本,app", "--,app",
            "a-very-long-name-that-goes--on-and-on,a-very-long-name-that-goes-o" })
    void nameIsOneThatAwsAccepts(String artifactId, String name) {
        ProjectStructure project = generate(CloudProvider.AWS, artifactId, new MavenBuildSystem(), "postgresql");
        assertThat(project).textFile("terraform/main.tf").contains("  name = \"" + name + "\"\n");
    }

    private ProjectStructure generate(CloudProvider cloud, String artifactId, BuildSystem buildSystem, String... dependencies) {
        return generate(new MutableProjectDescription(), cloud, artifactId, buildSystem, dependencies);
    }

    private ProjectStructure generate(MutableProjectDescription description, CloudProvider cloud, String artifactId,
            BuildSystem buildSystem, String... dependencies) {
        description.setCloud(cloud);
        description.setArtifactId(artifactId);
        description.setBuildSystem(buildSystem);
        for (String id : dependencies) {
            description.addDependency(id, Dependency.withCoordinates("com.example", id));
        }
        return new ProjectAssetTester().withIndentingWriterFactory()
                .withConfiguration(TerraformProjectGenerationConfiguration.class, GitProjectGenerationConfiguration.class)
                .withDirectory(this.directory)
                .generate(description);
    }

}
