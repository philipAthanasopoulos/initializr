package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.buildsystem.Dependency;
import io.spring.initializr.generator.buildsystem.maven.MavenBuildSystem;
import io.spring.initializr.generator.language.java.JavaLanguage;
import io.spring.initializr.generator.project.AssociationDescription;
import io.spring.initializr.generator.project.AssociationType;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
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
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Tests that the classes written for two associated entities fit together.
 */
class AssociationSourceCodeTests {

    private static final String SOURCES = "src/main/java/com/example/demo/";

    @TempDir
    Path directory;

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
        assertThat(read(project, "mcpServices/BookMcpService.java")).contains("createBook(@McpToolParam String title)")
                .contains("book.setTitle(title);")
                .doesNotContain("setId(");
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
