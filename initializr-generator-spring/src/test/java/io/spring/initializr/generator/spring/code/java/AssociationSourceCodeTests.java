package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.buildsystem.Dependency;
import io.spring.initializr.generator.buildsystem.maven.MavenBuildSystem;
import io.spring.initializr.generator.language.java.JavaLanguage;
import io.spring.initializr.generator.project.AssociationDescription;
import io.spring.initializr.generator.project.AssociationType;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.McpOperation;
import io.spring.initializr.generator.project.MutableProjectDescription;
import io.spring.initializr.generator.spring.code.SourceCodeProjectGenerationConfiguration;
import io.spring.initializr.generator.test.project.ProjectAssetTester;
import io.spring.initializr.generator.test.project.ProjectStructure;
import io.spring.initializr.generator.version.Version;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * Tests that the classes written for the entities fit together.
 */
class AssociationSourceCodeTests {

    private static final String SOURCES = "src/main/java/com/example/demo/";

    @TempDir
    Path directory;

    private Consumer<MutableProjectDescription> options = (description) -> {
    };

    @ParameterizedTest
    @EnumSource(AssociationType.class)
    void serviceOnlyCallsMethodsThatTheEntityHas(AssociationType type) throws Exception {
        ProjectStructure project = generate(new AssociationDescription("OrderItem", "GiftCard", type));
        for (String name : List.of("OrderItem", "GiftCard")) {
            String entity = read(project, "domain/" + name + ".java");
            Matcher calls = Pattern.compile("(?:existing" + name + "|" + name.toLowerCase() + ")\\.([gs]et\\w+)\\(")
                    .matcher(read(project, "services/" + name + "Service.java"));
            assertThat(calls.results().map((call) -> call.group(1)).toList()).isNotEmpty()
                    .allSatisfy((method) -> assertThat(entity).contains(" " + method + "("));
        }
    }

    @Test
    void manyToManyHasOneOwner() throws Exception {
        ProjectStructure project = generate(new AssociationDescription("Book", "Genre", AssociationType.MANY_TO_MANY));
        assertThat(read(project, "domain/Book.java")).contains("@ManyToMany\n").contains("List<Genre> genres;");
        assertThat(read(project, "domain/Genre.java")).contains("@ManyToMany(mappedBy = \"genres\")\n");
    }

    @Test
    void fieldsKeepTheCapitalsOfTheirEntity() throws Exception {
        ProjectStructure project = generate(new AssociationDescription("OrderItem", "GiftCard", AssociationType.ONE_TO_MANY));
        assertThat(read(project, "domain/OrderItem.java")).contains("@OneToMany(mappedBy = \"orderItem\")")
                .contains("List<GiftCard> giftCards;")
                .contains("public List<GiftCard> getGiftCards()");
        assertThat(read(project, "domain/GiftCard.java")).contains("@JoinColumn(name = \"order_item_id\")")
                .contains("OrderItem orderItem;");
    }

    @Test
    void jacksonIsOnlyUsedWithARestController() throws Exception {
        AssociationDescription association = new AssociationDescription("Book", "Genre", AssociationType.MANY_TO_MANY);
        assertThat(read(generate(association), "domain/Genre.java")).contains("@JsonIgnore");
        DomainClassDescription book = entity("Book");
        DomainClassDescription genre = entity("Genre");
        book.setGenerateRestController(false);
        genre.setGenerateRestController(false);
        assertThat(read(generate(List.of(book, genre), List.of(association)), "domain/Genre.java")).doesNotContain("JsonIgnore");
    }

    @Test
    void unknownEntityIsRefused() {
        AssociationDescription association = new AssociationDescription("Book", "Genre", AssociationType.ONE_TO_MANY);
        assertThatIllegalArgumentException().isThrownBy(() -> generate(List.of(entity("Book")), List.of(association)));
    }

    @Test
    void cacheIsOnlyUsedForWhatHibernateKeepsUpToDate() throws Exception {
        AssociationDescription association = new AssociationDescription("Book", "Genre", AssociationType.MANY_TO_MANY);
        ProjectStructure project = generate(association, "data-jpa", "cache-caffeine");
        assertThat(read(project, "domain/Book.java")).contains("@Cacheable\n")
                .contains("@ManyToMany\n    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)\n    private List<Genre> genres;");
        assertThat(read(project, "domain/Genre.java")).contains("@Cacheable\n").doesNotContain("@Cache(");
        assertThat(read(project, "repositories/BookRepository.java"))
                .contains("@QueryHints(@QueryHint(name = \"org.hibernate.cacheable\", value = \"true\"))\n    List<Book> findAll();");
        assertThat(read(project, "config/CacheRegionFactory.java")).startsWith("package com.example.demo.config;")
                .contains("CaffeineConfiguration");
    }

    @Test
    void redisIsUsedWithBothCaches() throws Exception {
        AssociationDescription association = new AssociationDescription("Book", "Genre", AssociationType.ONE_TO_MANY);
        // With both, it is the one that is shared
        ProjectStructure project = generate(association, "data-jpa", "cache-caffeine", "cache-redis");
        assertThat(read(project, "config/CacheRegionFactory.java")).contains("RedissonConfiguration")
                .doesNotContain("CaffeineConfiguration");
    }

    @Test
    void cacheNeedsJpa() throws Exception {
        AssociationDescription association = new AssociationDescription("Book", "Genre", AssociationType.MANY_TO_MANY);
        ProjectStructure project = generate(association, "cache-redis");
        assertThat(read(project, "domain/Book.java")).doesNotContain("Cache");
        assertThat(project).doesNotContainFiles(SOURCES + "config/CacheRegionFactory.java");
    }

    @Test
    void mcpServicesAreNotContributedByDefault() {
        ProjectStructure project = generate(new AssociationDescription("Book", "Genre", AssociationType.ONE_TO_MANY));
        assertThat(project).doesNotContainFiles(SOURCES + "mcpServices/BookMcpService.java");
    }

    @Test
    void mcpServicesImportWhatTheyUse() throws Exception {
        ProjectStructure project = generate(new AssociationDescription("Book", "Genre", AssociationType.ONE_TO_MANY),
                "spring-ai-mcp-server");
        assertThat(read(project, "mcpServices/BookMcpService.java")).contains("import com.example.demo.domain.Book;");
    }

    @Test
    void idCanBeAnyOfTheFields() throws Exception {
        DomainClassDescription book = entity("Book");
        book.setFields(List.of(new FieldDescription("title", "java.lang.String"), new FieldDescription("id", "java.lang.Long")));
        ProjectStructure project = generate(List.of(book), List.of(), "spring-ai-mcp-server");
        assertThat(read(project, "repositories/BookRepository.java")).contains("JpaRepository<Book, Long>");
        assertThat(read(project, "controllers/api/BookController.java")).contains("getBookById(@PathVariable Long id)");
        assertThat(read(project, "mcpServices/BookMcpService.java")).contains("createBook(@McpToolParam(description = \"The title of the book\", required = false) String title)")
                .contains("madeBook.setTitle(title);")
                .doesNotContain("setId(");
    }

    @Test
    void primaryKeyIsTheMarkedField() throws Exception {
        DomainClassDescription book = entity("Book");
        FieldDescription isbn = new FieldDescription("isbn", "java.lang.String");
        isbn.setPrimaryKey(true);
        // Another field can still be called "id"
        book.setFields(List.of(new FieldDescription("id", "java.lang.Long"), isbn));
        book.setGenerateFrontendController(true);
        ProjectStructure project = generate(List.of(book), List.of(), "spring-ai-mcp-server");
        assertThat(read(project, "domain/Book.java")).contains("    private Long id;\n\n    @Id\n    private String isbn;")
                .doesNotContain("@GeneratedValue");
        assertThat(read(project, "repositories/BookRepository.java")).contains("JpaRepository<Book, String>");
        assertThat(read(project, "mcpServices/BookMcpService.java")).contains("return bookService.getBookById(isbn);")
                .contains("return bookService.updateBook(toBook(id), isbn);");
        assertThat(read(project, "../../../../resources/templates/book/add.html")).contains("*{isbn}", "*{id}");
        assertThat(read(project, "../../../../resources/templates/book/edit.html")).contains("(id=${book.isbn})", "*{id}")
                .doesNotContain("*{isbn}");
    }

    @Test
    void entityWithoutPrimaryKeyIsRefused() {
        DomainClassDescription book = entity("Book");
        book.setFields(List.of(new FieldDescription("title", "java.lang.String")));
        assertThatIllegalStateException().isThrownBy(() -> generate(List.of(book), List.of()));
    }

    @Test
    void transactionsAndLocksAreOnlyWrittenWhenAskedFor() throws Exception {
        DomainClassDescription book = entity("Book");
        book.setGenerateFrontendController(true);
        List<String> files = List.of("domain/Book.java", "repositories/BookRepository.java", "services/BookService.java", "../../../../resources/templates/book/edit.html");
        assertThat(readAll(generate(List.of(book), List.of()), files)).doesNotContain("@Transactional", "@Lock", "ersion");

        this.options = (description) -> description.setTransactional(true);
        assertThat(readAll(generate(List.of(book), List.of()), files)).contains("@Transactional(readOnly = true)\n", "@Transactional\n")
                .doesNotContain("@Lock", "ersion");

        this.options = (description) -> description.setLocking(LockingType.OPTIMISTIC);
        assertThat(readAll(generate(List.of(book), List.of()), files)).contains("@Version\n    private Long version;", "saveAndFlush(", "*{version}")
                .doesNotContain("@Transactional", "@Lock");

        // The lock is held until the transaction ends, so there has to be one
        this.options = (description) -> description.setLocking(LockingType.PESSIMISTIC);
        assertThat(readAll(generate(List.of(book), List.of()), files))
                .contains("@Transactional\n", "@Lock(LockModeType.PESSIMISTIC_WRITE)", "Optional<Book> findByIdForUpdate(@Param(\"id\") Long id);")
                .doesNotContain("ersion");
    }

    @Test
    void numbersOfSqliteComeFromTheSameTransaction() throws Exception {
        assertThat(read(generate(List.of(entity("Book")), List.of(), "sqlite"), "domain/Book.java")).contains("@GeneratedValue\n");
        this.options = (description) -> description.setTransactional(true);
        assertThat(read(generate(List.of(entity("Book")), List.of(), "sqlite"), "domain/Book.java"))
                .contains("@GeneratedValue(strategy = GenerationType.IDENTITY)\n");
        assertThat(read(generate(List.of(entity("Book")), List.of(), "h2"), "domain/Book.java")).contains("@GeneratedValue\n");
    }

    @Test
    void mcpToolsSayWhatTheyDo() throws Exception {
        String tools = read(generate(new AssociationDescription("OrderItem", "GiftCard", AssociationType.MANY_TO_MANY), "spring-ai-mcp-server"),
                "mcpServices/OrderItemMcpService.java");
        String readOnly = "annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, openWorldHint = false))";
        assertThat(tools).contains("import org.springframework.ai.mcp.annotation.McpTool;")
                .contains("name = \"get-order-items\", description = \"Returns all order items\", " + readOnly)
                .contains("name = \"get-order-item-by-id\", description = \"Returns the order item with this id\", " + readOnly)
                .contains("name = \"create-order-item\"", "name = \"update-order-item\"", "name = \"delete-order-item-by-id\"")
                .contains("The ids of all gift cards of the order item\", required = false) List<Long> giftCardIds");
    }

    @Test
    void mcpToolsAreOnlyWrittenForTheChosenOperations() throws Exception {
        DomainClassDescription book = entity("Book");
        book.setMcpOperations(EnumSet.of(McpOperation.GET_ALL, McpOperation.DELETE));
        DomainClassDescription genre = entity("Genre");
        genre.setMcpOperations(EnumSet.of(McpOperation.UPDATE));
        DomainClassDescription secret = entity("Secret");
        secret.setMcpOperations(Set.of());
        ProjectStructure project = generate(List.of(book, genre, secret), List.of(), "spring-ai-mcp-server");
        assertThat(read(project, "mcpServices/BookMcpService.java")).contains("get-books", "delete-book-by-id")
                .doesNotContain("get-book-by-id", "create-book", "update-book", "toBook(");
        assertThat(read(project, "mcpServices/GenreMcpService.java")).contains("update-genre", "private Genre toGenre(")
                .doesNotContain("get-genre", "create-genre", "delete-genre");
        assertThat(project).doesNotContainFiles(SOURCES + "mcpServices/SecretMcpService.java");
        // The REST API is another choice
        assertThat(project).containsFiles(SOURCES + "controllers/api/SecretController.java");
    }

    @Test
    void mcpAnnotationsAreThoseOfTheSpringBootVersion() throws Exception {
        this.options = (description) -> description.setPlatformVersion(Version.parse("3.5.9"));
        assertThat(read(generate(List.of(entity("Book")), List.of(), "spring-ai-mcp-server"), "mcpServices/BookMcpService.java"))
                .contains("import org.springaicommunity.mcp.annotation.McpTool;")
                .doesNotContain("org.springframework.ai");
    }

    private String readAll(ProjectStructure project, List<String> files) throws Exception {
        StringBuilder all = new StringBuilder();
        for (String file : files) {
            all.append(read(project, file));
        }
        return all.toString();
    }

    private String read(ProjectStructure project, String file) throws Exception {
        return Files.readString(project.getProjectDirectory().resolve(SOURCES + file)).replace("\r\n", "\n");
    }

    private ProjectStructure generate(AssociationDescription association, String... dependencies) {
        return generate(List.of(entity(association.getFirstClassName()), entity(association.getSecondClassName())),
                List.of(association), dependencies);
    }

    private ProjectStructure generate(List<DomainClassDescription> entities, List<AssociationDescription> associations,
            String... dependencies) {
        return new ProjectAssetTester().withIndentingWriterFactory()
                .withConfiguration(SourceCodeProjectGenerationConfiguration.class, JavaProjectGenerationConfiguration.class)
                .withDirectory(this.directory)
                .withDescriptionCustomizer((description) -> {
                    description.setDomainClassDescriptions(entities);
                    description.setAssociationDescriptions(associations);
                    description.setLanguage(new JavaLanguage());
                    description.setPlatformVersion(Version.parse("4.0.0"));
                    description.setBuildSystem(new MavenBuildSystem());
                    this.options.accept(description);
                    for (String id : dependencies) {
                        description.addDependency(id, Dependency.withCoordinates("com.example", id));
                    }
                })
                .generate(new MutableProjectDescription());
    }

    private DomainClassDescription entity(String name) {
        DomainClassDescription entity = new DomainClassDescription();
        entity.setClassName(name);
        entity.setFields(List.of(new FieldDescription("id", "java.lang.Long"), new FieldDescription("name", "java.lang.String")));
        entity.setGenerateRestController(true);
        return entity;
    }

}
