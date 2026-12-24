package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.buildsystem.maven.MavenBuildSystem;
import io.spring.initializr.generator.language.java.JavaLanguage;
import io.spring.initializr.generator.project.AssociationDescription;
import io.spring.initializr.generator.project.AssociationType;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.MutableProjectDescription;
import io.spring.initializr.generator.spring.code.SourceCodeProjectGenerationConfiguration;
import io.spring.initializr.generator.test.project.ProjectAssetTester;
import io.spring.initializr.generator.version.Version;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import javax.tools.ToolProvider;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Compiles and starts a generated project, and uses its associations over HTTP.
 */
class AssociationIntegrationTests {

    @TempDir
    Path directory;

    private String address;

    @BeforeAll
    static void keepTheLoggingOfTheTests() {
        System.setProperty(LoggingSystem.SYSTEM_PROPERTY, LoggingSystem.NONE);
    }

    @AfterAll
    static void resetLogging() {
        System.clearProperty(LoggingSystem.SYSTEM_PROPERTY);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void associationsWorkInARunningProject(boolean useLombok) throws Exception {
        ClassLoader original = Thread.currentThread().getContextClassLoader();
        try (URLClassLoader classLoader = new URLClassLoader(new URL[]{compile(generate(useLombok)).toUri().toURL()}, original)) {
            Thread.currentThread().setContextClassLoader(classLoader);
            try (ConfigurableApplicationContext context = new SpringApplicationBuilder(classLoader.loadClass("com.example.demo.DemoApplication"))
                    .run("--server.port=0", "--spring.datasource.url=jdbc:h2:mem:" + useLombok, "--spring.jpa.hibernate.ddl-auto=create")) {
                this.address = "http://localhost:" + context.getEnvironment().getProperty("local.server.port") + "/api/";
                useAssociations();
                // The MCP tools answer with this
                Object employees = ReflectionTestUtils.invokeMethod(context.getBean("employeeService"), "getAllEmployees");
                assertThat(employees.toString()).contains("Employee");
            }
        } finally {
            Thread.currentThread().setContextClassLoader(original);
        }
    }

    private void useAssociations() throws Exception {
        call(200, "POST", "authors", "{'name': 'Ann'}");
        call(200, "POST", "authors", "{'name': 'Bob'}");
        call(200, "POST", "genres", "{'name': 'Drama'}");
        call(200, "POST", "passports", "{'name': 'X1'}");
        call(200, "PATCH", "authors/1", "{'passport': {'id': 1}}");
        call(200, "POST", "books", "{'name': 'Emma', 'author': {'id': 1}, 'genres': [{'id': 1}]}");

        // Both ends can be read, and only the one with the foreign key shows the other
        assertThat(call(200, "GET", "books", null)).contains("\"name\":\"Emma\"", "\"name\":\"Ann\"", "\"name\":\"Drama\"", "\"name\":\"X1\"");
        assertThat(call(200, "GET", "authors/1", null)).contains("X1").doesNotContain("Emma");
        assertThat(call(200, "GET", "genres/1", null)).doesNotContain("Emma");
        assertThat(call(200, "GET", "passports/1", null)).doesNotContain("Ann");

        // An update only changes what is sent
        call(200, "PATCH", "books/1", "{'name': 'Dune'}");
        assertThat(call(200, "GET", "books/1", null)).contains("Dune", "Ann", "Drama");
        call(200, "PATCH", "books/1", "{'author': {'id': 2}}");
        assertThat(call(200, "GET", "books/1", null)).contains("Dune", "Bob", "Drama").doesNotContain("Ann");

        call(404, "GET", "books/999", null);
        call(404, "PATCH", "books/999", "{'name': 'Ghost'}");
        assertThat(call(200, "GET", "books", null)).doesNotContain("Ghost");

        // An entity that is linked to itself
        call(200, "POST", "employees", "{'name': 'Boss'}");
        call(200, "POST", "employees", "{'name': 'Kim', 'employee': {'id': 1}}");
        assertThat(call(200, "GET", "employees/2", null)).contains("Kim", "Boss");

        // What is in use stays
        call(409, "DELETE", "authors/2", null);
        call(409, "DELETE", "genres/1", null);
        call(409, "DELETE", "passports/1", null);
        assertThat(call(200, "GET", "books/1", null)).contains("Bob", "Drama");
        call(200, "DELETE", "books/1", null);
        call(200, "DELETE", "authors/2", null);
    }

    private String call(int status, String method, String path, String json) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(this.address + path)).header("Content-Type", "application/json")
                .method(method, (json != null) ? HttpRequest.BodyPublishers.ofString(json.replace('\'', '"')) : HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(method + " " + path + ": " + response.body()).isEqualTo(status);
        return response.body();
    }

    private Path compile(Path project) throws Exception {
        Path classes = Files.createDirectory(this.directory.resolve("classes"));
        List<String> arguments = new ArrayList<>(List.of("-d", classes.toString(), "-parameters", "-proc:full",
                "-classpath", System.getProperty("java.class.path")));
        try (Stream<Path> files = Files.walk(project.resolve("src/main/java"))) {
            files.map(Path::toString).filter((file) -> file.endsWith(".java")).forEach(arguments::add);
        }
        assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, arguments.toArray(String[]::new))).isZero();
        return classes;
    }

    private Path generate(boolean useLombok) {
        return new ProjectAssetTester().withIndentingWriterFactory()
                .withConfiguration(SourceCodeProjectGenerationConfiguration.class, JavaProjectGenerationConfiguration.class)
                .withDirectory(this.directory)
                .withDescriptionCustomizer((description) -> {
                    description.setDomainClassDescriptions(Stream.of("Author", "Book", "Genre", "Passport", "Employee")
                            .map((name) -> new DomainClassDescription(name, List.of(new FieldDescription("id", "java.lang.Long"),
                                    new FieldDescription("name", "java.lang.String")), true, false, useLombok))
                            .toList());
                    description.setAssociationDescriptions(List.of(
                            new AssociationDescription("Author", "Book", AssociationType.ONE_TO_MANY),
                            new AssociationDescription("Book", "Genre", AssociationType.MANY_TO_MANY),
                            new AssociationDescription("Author", "Passport", AssociationType.ONE_TO_ONE),
                            new AssociationDescription("Employee", "Employee", AssociationType.MANY_TO_ONE)));
                    description.setLanguage(new JavaLanguage());
                    description.setPlatformVersion(Version.parse("3.4.0"));
                    description.setBuildSystem(new MavenBuildSystem());
                })
                .generate(new MutableProjectDescription())
                .getProjectDirectory();
    }

}
