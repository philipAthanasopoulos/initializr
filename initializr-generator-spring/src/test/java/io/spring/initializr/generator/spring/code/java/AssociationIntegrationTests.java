package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.buildsystem.Dependency;
import io.spring.initializr.generator.buildsystem.maven.MavenBuildSystem;
import io.spring.initializr.generator.language.java.JavaLanguage;
import io.spring.initializr.generator.project.Architecture;
import io.spring.initializr.generator.project.AssociationDescription;
import io.spring.initializr.generator.project.AssociationType;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.DtoDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.MutableProjectDescription;
import io.spring.initializr.generator.spring.code.SourceCodeProjectGenerationConfiguration;
import io.spring.initializr.generator.test.project.ProjectAssetTester;
import io.spring.initializr.generator.version.Version;
import jakarta.persistence.EntityManagerFactory;
import org.assertj.core.api.ThrowingConsumer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.ReflectionUtils;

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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Compiles and starts a generated project, and uses its associations over HTTP and with its MCP tools.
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
    @CsvSource({"false, false, NONE", "true, true, NONE", "true, false, OPTIMISTIC", "false, true, OPTIMISTIC", "false, true, PESSIMISTIC"})
    void associationsWorkInARunningProject(boolean useLombok, boolean transactional, LockingType locking) throws Exception {
        run(generate(useLombok, transactional, locking), "" + locking + transactional, (context) -> {
            useAssociations();
            useTools(context);
            if (locking == LockingType.OPTIMISTIC) {
                useVersions();
            }
            if (locking == LockingType.PESSIMISTIC) {
                waitForLock(context);
            }
        });
    }

    @ParameterizedTest
    @EnumSource(Architecture.class)
    void dtosWorkInARunningProject(Architecture architecture) throws Exception {
        Path project = generate(false, false, LockingType.OPTIMISTIC, (description) -> {
            description.setArchitecture(architecture);
            description.getDomainClassDescriptions().forEach((entity) -> entity.setDtos(switch (entity.getClassName()) {
                case "Author" -> List.of(new DtoDescription(null, DtoDescription.Use.RECEIVED, List.of("name", "passportId")),
                        new DtoDescription("PublicAuthor", DtoDescription.Use.RETURNED, List.of("id")));
                // Can be linked to without one
                case "Genre" -> List.of();
                default -> List.of(new DtoDescription());
            }));
        });
        run(project, "dtos" + architecture, this::useDtos);
    }

    private void run(Path project, String database, ThrowingConsumer<ConfigurableApplicationContext> use) throws Exception {
        ClassLoader original = Thread.currentThread().getContextClassLoader();
        try (URLClassLoader classLoader = new URLClassLoader(new URL[]{compile(project).toUri().toURL()}, original)) {
            Thread.currentThread().setContextClassLoader(classLoader);
            try (ConfigurableApplicationContext context = new SpringApplicationBuilder(classLoader.loadClass("com.example.demo.DemoApplication"))
                    .run("--server.port=0", "--spring.datasource.url=jdbc:h2:mem:" + database, "--spring.jpa.hibernate.ddl-auto=create")) {
                this.address = "http://localhost:" + context.getEnvironment().getProperty("local.server.port") + "/api/";
                use.accept(context);
            }
        } finally {
            Thread.currentThread().setContextClassLoader(original);
        }
    }

    private void useDtos(ConfigurableApplicationContext context) throws Exception {
        // Only what the DTO has is returned
        call(200, "POST", "passports", "{'name': 'X1'}");
        assertThat(call(200, "POST", "authors", "{'name': 'Ann', 'passportId': 1}")).isEqualTo("{\"id\":1,\"version\":0}");
        assertThat(context.getBean(EntityManagerFactory.class).createEntityManager().createQuery("select a.name || a.passport.name from Author a", String.class).getSingleResult())
                .isEqualTo("AnnX1");

        call(200, "POST", "genres", "{'code': 'D', 'name': 'Drama'}");
        call(200, "POST", "books", "{'name': 'Emma', 'authorId': 1, 'genreIds': ['D']}");
        assertThat(call(200, "GET", "books", null)).isEqualTo("[{\"id\":1,\"name\":\"Emma\",\"authorId\":1,\"genreIds\":[\"D\"],\"version\":0}]");
        call(400, "POST", "books", "{'authorId': 999}");

        // An update only changes what is sent
        assertThat(call(200, "PATCH", "books/1", "{'name': 'Dune', 'version': 0}")).contains("Dune", "\"authorId\":1", "\"genreIds\":[\"D\"]", "\"version\":1");
        call(409, "PATCH", "books/1", "{'name': 'Stale', 'version': 0}");
        assertThat(call(200, "PATCH", "books/1", "{'genreIds': []}")).contains("Dune", "\"genreIds\":[]");

        call(200, "POST", "employees", "{'name': 'Boss'}");
        assertThat(call(200, "POST", "employees", "{'name': 'Kim', 'employeeId': 1}")).contains("\"employeeId\":1");

        // The tools take and return the same
        call(200, "POST", "passports", "{'name': 'X2'}");
        Object author = ReflectionTestUtils.invokeMethod(context.getBean("authorMcpService"), "createAuthor", "Bob", 2L);
        assertThat(author.getClass().getSimpleName()).isEqualTo("PublicAuthor");
        Object book = ReflectionTestUtils.invokeMethod(context.getBean("bookMcpService"), "createBook", "Emma", 2L, List.of("D"));
        assertThat(book).hasToString("BookDto[id=2, name=Emma, authorId=2, genreIds=[D], version=0]");
    }

    private void useAssociations() throws Exception {
        call(200, "POST", "authors", "{'name': 'Ann'}");
        call(200, "POST", "authors", "{'name': 'Bob'}");
        call(200, "POST", "genres", "{'code': 'D', 'name': 'Drama'}");
        // The key of a genre is not generated
        call(400, "POST", "genres", "{'name': 'Crime'}");
        call(409, "POST", "genres", "{'code': 'D', 'name': 'Crime'}");
        // The key of an author is, so a new one never replaces another
        assertThat(call(200, "POST", "authors", "{'id': 1, 'name': 'Eve'}")).contains("\"id\":3");
        call(200, "POST", "passports", "{'name': 'X1'}");
        call(200, "PATCH", "authors/1", "{'passport': {'id': 1}}");
        call(200, "POST", "books", "{'name': 'Emma', 'author': {'id': 1}, 'genres': [{'code': 'D'}]}");

        // Both ends can be read, and only the one with the foreign key shows the other
        assertThat(call(200, "GET", "books", null)).contains("\"name\":\"Emma\"", "\"name\":\"Ann\"", "\"name\":\"Drama\"", "\"name\":\"X1\"");
        assertThat(call(200, "GET", "authors/1", null)).contains("X1").doesNotContain("Emma");
        assertThat(call(200, "GET", "genres/D", null)).doesNotContain("Emma");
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
        call(409, "DELETE", "genres/D", null);
        call(409, "DELETE", "passports/1", null);
        assertThat(call(200, "GET", "books/1", null)).contains("Bob", "Drama");
        call(200, "DELETE", "books/1", null);
        call(200, "DELETE", "authors/2", null);
        call(200, "DELETE", "authors/1", null);
        call(200, "DELETE", "passports/1", null);
        call(400, "POST", "books", "{'name': 'Emma', 'author': {'id': 999}}");
    }

    private void useTools(ConfigurableApplicationContext context) throws Exception {
        Object genres = context.getBean("genreMcpService");
        Object books = context.getBean("bookMcpService");
        ReflectionTestUtils.invokeMethod(genres, "createGenre", "C", "Crime");
        // Hibernate changes these lists, so what the assistant sends must not be used as it is
        Object book = ReflectionTestUtils.invokeMethod(books, "createBook", "Emma", 3L, List.of("C", "D"));
        Long id = (Long) ReflectionTestUtils.getField(book, "id");
        assertThat(ReflectionTestUtils.getField(ReflectionTestUtils.getField(book, "author"), "name")).isEqualTo("Eve");
        assertThat((List<?>) ReflectionTestUtils.getField(book, "genres")).hasSize(2);

        boolean hasVersion = ReflectionUtils.findField(book.getClass(), "version") != null;
        Object[] changes = hasVersion ? new Object[]{id, "Dune", null, List.of("C"), null} : new Object[]{id, "Dune", null, List.of("C")};
        ReflectionTestUtils.invokeMethod(books, "updateBook", changes);
        assertThat(call(200, "GET", "books/" + id, null)).contains("Dune", "Eve", "Crime").doesNotContain("Drama");
        assertThat((Object) ReflectionTestUtils.invokeMethod(books, "getBookById", id)).hasFieldOrPropertyWithValue("name", "Dune");
        assertThat((List<?>) ReflectionTestUtils.invokeMethod(books, "getAllBooks")).hasSize(1);

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(genres, "deleteGenreById", "C")).hasMessageContaining("Genre is still in use");
        assertThat((String) ReflectionTestUtils.invokeMethod(books, "deleteBookById", id)).isEqualTo("Book deleted");
        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(books, "deleteBookById", id)).hasMessageContaining("404");
    }

    private void useVersions() throws Exception {
        assertThat(call(200, "GET", "genres/C", null)).contains("\"version\":0");
        call(200, "PATCH", "genres/C", "{'name': 'Noir', 'version': 0}");
        call(409, "PATCH", "genres/C", "{'name': 'Stale', 'version': 0}");
        assertThat(call(200, "GET", "genres/C", null)).contains("Noir", "\"version\":1");
    }

    private void waitForLock(ConfigurableApplicationContext context) throws Exception {
        CompletableFuture<String> update = new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).execute((status) -> {
            ReflectionTestUtils.invokeMethod(context.getBean("genreRepository"), "findByIdForUpdate", "C");
            CompletableFuture<String> waiting = CompletableFuture.supplyAsync(() -> {
                try {
                    return call(200, "PATCH", "genres/C", "{'name': 'Noir'}");
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
            assertThatThrownBy(() -> waiting.get(300, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            return waiting;
        });
        assertThat(update.get(10, TimeUnit.SECONDS)).contains("Noir");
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

    private Path generate(boolean useLombok, boolean transactional, LockingType locking) {
        return generate(useLombok, transactional, locking, (description) -> {
        });
    }

    private Path generate(boolean useLombok, boolean transactional, LockingType locking, Consumer<MutableProjectDescription> options) {
        FieldDescription code = new FieldDescription("code", "java.lang.String");
        code.setPrimaryKey(true);
        return new ProjectAssetTester().withIndentingWriterFactory()
                .withConfiguration(SourceCodeProjectGenerationConfiguration.class, JavaProjectGenerationConfiguration.class)
                .withDirectory(this.directory)
                .withDescriptionCustomizer((description) -> {
                    description.setDomainClassDescriptions(Stream.of("Author", "Book", "Genre", "Passport", "Employee")
                            .map((name) -> new DomainClassDescription(name, List.of(name.equals("Genre") ? code : new FieldDescription("id", "java.lang.Long"),
                                    new FieldDescription("name", "java.lang.String")), true, false, useLombok))
                            .toList());
                    description.setTransactional(transactional);
                    description.setLocking(locking);
                    description.addDependency("spring-ai-mcp-server", Dependency.withCoordinates("com.example", "mcp"));
                    description.setAssociationDescriptions(List.of(
                            new AssociationDescription("Author", "Book", AssociationType.ONE_TO_MANY),
                            new AssociationDescription("Book", "Genre", AssociationType.MANY_TO_MANY),
                            new AssociationDescription("Author", "Passport", AssociationType.ONE_TO_ONE),
                            new AssociationDescription("Employee", "Employee", AssociationType.MANY_TO_ONE)));
                    description.setLanguage(new JavaLanguage());
                    description.setPlatformVersion(Version.parse("4.0.0"));
                    description.setBuildSystem(new MavenBuildSystem());
                    options.accept(description);
                })
                .generate(new MutableProjectDescription())
                .getProjectDirectory();
    }

}
