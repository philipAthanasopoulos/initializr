package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.buildsystem.Dependency;
import io.spring.initializr.generator.buildsystem.maven.MavenBuildSystem;
import io.spring.initializr.generator.language.java.JavaLanguage;
import io.spring.initializr.generator.project.AssociationDescription;
import io.spring.initializr.generator.project.AssociationType;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.MutableProjectDescription;
import io.spring.initializr.generator.spring.build.BuildProjectGenerationConfiguration;
import io.spring.initializr.generator.spring.build.maven.MavenProjectGenerationConfiguration;
import io.spring.initializr.generator.spring.code.SourceCodeProjectGenerationConfiguration;
import io.spring.initializr.generator.test.InitializrMetadataTestBuilder;
import io.spring.initializr.generator.test.project.ProjectAssetTester;
import io.spring.initializr.generator.test.project.ProjectStructure;
import io.spring.initializr.generator.version.Version;
import io.spring.initializr.metadata.InitializrMetadata;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link GraphQlProjectGenerationConfiguration}.
 */
class GraphQlProjectGenerationConfigurationTests {

    private static final String SCHEMA = "src/main/resources/graphql/schema.graphqls";
    private static final String CONTROLLERS = "src/main/java/com/example/demo/controllers/graphql/";

    @TempDir
    Path directory;

    @Test
    void projectWithoutGraphQlHasNothingOfIt() {
        DomainClassDescription book = entity("Book", field("id", "java.lang.Long"));
        book.setGenerateGraphQlController(false);
        book.setGenerateRestController(true);
        ProjectStructure project = generate(LockingType.NONE, List.of(), book);
        assertThat(project).doesNotContainDirectories("apollo-client", "src/main/resources/graphql", CONTROLLERS);
        assertThat(project).textFile("pom.xml").doesNotContain("graphql");
    }

    @Test
    void schemaHasTheEntitiesAndTheirLinks() {
        ProjectStructure project = generate(LockingType.NONE, List.of(new AssociationDescription("Author", "Book", AssociationType.ONE_TO_MANY)),
                entity("Author", field("id", "java.lang.Long"), field("name", "java.lang.String")),
                entity("Book", key("isbn", "java.lang.String"), field("pages", "java.lang.Short"), field("published", "java.time.LocalDate")));
        assertThat(project).textFile(SCHEMA).containsExactly(
                "scalar LocalDate",
                "",
                "type Query {",
                "	authors: [Author!]!",
                "	author(id: ID!): Author",
                "	books: [Book!]!",
                "	book(isbn: ID!): Book",
                "}",
                "",
                "type Mutation {",
                "	createAuthor(input: AuthorInput!): Author!",
                "	\"What is left out stays the same.\"",
                "	updateAuthor(id: ID!, input: AuthorInput!): Author!",
                "	deleteAuthor(id: ID!): Boolean!",
                "	createBook(isbn: ID!, input: BookInput!): Book!",
                "	\"What is left out stays the same.\"",
                "	updateBook(isbn: ID!, input: BookInput!): Book!",
                "	deleteBook(isbn: ID!): Boolean!",
                "}",
                "",
                "type Author {",
                "	id: ID!",
                "	name: String",
                "	books: [Book!]",
                "}",
                "",
                "input AuthorInput {",
                "	name: String",
                "}",
                "",
                "type Book {",
                "	isbn: ID!",
                "	pages: Int",
                "	published: LocalDate",
                "	author: Author",
                "}",
                "",
                "input BookInput {",
                "	pages: Int",
                "	published: LocalDate",
                "	author: AuthorKey",
                "}",
                "",
                "input AuthorKey {",
                "	id: ID!",
                "}");
        assertThat(project).textFile("src/main/java/com/example/demo/config/GraphQlScalars.java")
                .contains(".scalar(scalar(\"LocalDate\", LocalDate::parse));", "import java.time.LocalDate;")
                .doesNotContain("Long::valueOf", "instanceof Date");
    }

    @Test
    void entityWithoutGraphQlIsLeftOutOfTheOthers() {
        DomainClassDescription author = entity("Author", field("id", "java.lang.Long"), field("name", "java.lang.String"));
        author.setGenerateGraphQlController(false);
        ProjectStructure project = generate(LockingType.NONE, List.of(new AssociationDescription("Author", "Book", AssociationType.ONE_TO_MANY)),
                author, entity("Book", field("id", "java.lang.Long"), field("title", "java.lang.String")));
        assertThat(project).textFile(SCHEMA).doesNotContain("uthor").doesNotContain("scalar");
        assertThat(project).textFile("apollo-client/book.js").doesNotContain("author");
        assertThat(project).doesNotContainFiles("apollo-client/author.js", "src/main/java/com/example/demo/config/GraphQlScalars.java");
    }

    @Test
    void entityWithOnlyAKeyHasNothingToUpdate() {
        ProjectStructure project = generate(LockingType.NONE, List.of(), entity("Tag", field("id", "java.util.UUID")));
        assertThat(project).textFile(SCHEMA).contains("	createTag: Tag!\n").doesNotContain("updateTag", "input");
        assertThat(project).textFile(CONTROLLERS + "TagGraphQlController.java").contains("Tag input = new Tag();").doesNotContain("updateTag");
        assertThat(project).textFile("apollo-client/tag.js").contains("mutation CreateTag {").doesNotContain("UPDATE_TAG");
    }

    @Test
    void queriesNeverHaveTheSameName() {
        ProjectStructure project = generate(LockingType.NONE, List.of(), entity("Sheep", field("id", "java.lang.Long")),
                entity("Book", field("id", "java.lang.Long")), entity("Books", field("id", "java.lang.Long")));
        assertThat(project).textFile(SCHEMA).contains("	allSheep: [Sheep!]!", "	sheep(id: ID!): Sheep", "	allBooks: [Book!]!", "	books(id: ID!): Books");
        assertThat(project).textFile("apollo-client/sheep.js").contains("GET_ALL_SHEEP = ", "GET_SHEEP = ");
    }

    @Test
    void controllerUsesTheServiceAndTheVersion() {
        ProjectStructure project = generate(LockingType.OPTIMISTIC, List.of(),
                entity("Book", key("isbn", "java.lang.String"), field("title", "java.lang.String")));
        assertThat(project).containsFiles("src/main/java/com/example/demo/services/BookService.java", CONTROLLERS + "GraphQlErrors.java");
        assertThat(project).textFile(CONTROLLERS + "BookGraphQlController.java").containsSubsequence(
                "@QueryMapping",
                "public List<Book> books() {",
                "return this.bookService.getAllBooks();",
                "public Book book(@Argument String isbn) {",
                "@MutationMapping",
                "public Book createBook(@Argument String isbn, @Argument Book input) {",
                "input.setIsbn(isbn);",
                "public Book updateBook(@Argument String isbn, @Argument Book input, @Argument Long version) {",
                "input.setVersion(version);",
                "return this.bookService.updateBook(input, isbn);");
        assertThat(project).textFile(SCHEMA).contains("updateBook(isbn: ID!, input: BookInput!, version: Long): Book!");
    }

    @Test
    void apolloClientFindsRecordsByTheirKey() {
        ProjectStructure project = generate(LockingType.NONE, List.of(new AssociationDescription("Client", "OrderItem", AssociationType.ONE_TO_MANY)),
                entity("Client", key("email", "java.lang.String")), entity("OrderItem", field("id", "java.lang.Long")));
        assertThat(project).textFile("apollo-client/apolloClient.js")
                .contains("http://localhost:8000/graphql", "Client: { keyFields: ['email'] },").doesNotContain("OrderItem");
        assertThat(project).containsFiles("apollo-client/client.js");
        assertThat(project).textFile("apollo-client/orderItem.js").contains("""
                export const ORDER_ITEM_FIELDS = gql`
                  fragment OrderItemFields on OrderItem {
                    id
                    client {
                      email
                    }
                  }
                `

                export const GET_ORDER_ITEMS = gql`
                  query GetOrderItems {
                    orderItems {
                      ...OrderItemFields
                    }
                  }
                  ${ORDER_ITEM_FIELDS}
                `
                """, """
                export const DELETE_ORDER_ITEM = gql`
                  mutation DeleteOrderItem($id: ID!) {
                    deleteOrderItem(id: $id)
                  }
                `
                """);
    }

    @Test
    void starterIsAddedOnce() {
        String starter = "<artifactId>spring-boot-starter-graphql</artifactId>";
        DomainClassDescription book = entity("Book", field("id", "java.lang.Long"));
        assertThat(generate(LockingType.NONE, List.of(), book)).textFile("pom.xml").containsOnlyOnce(starter);
        assertThat(generate(LockingType.NONE, List.of(), List.of("graphql"), book)).textFile("pom.xml").containsOnlyOnce("graphql</artifactId>");
    }

    private ProjectStructure generate(LockingType locking, List<AssociationDescription> links, DomainClassDescription... entities) {
        return generate(locking, links, List.of(), entities);
    }

    private ProjectStructure generate(LockingType locking, List<AssociationDescription> links, List<String> dependencies, DomainClassDescription... entities) {
        MutableProjectDescription description = new MutableProjectDescription();
        description.setLanguage(new JavaLanguage());
        description.setBuildSystem(new MavenBuildSystem());
        description.setPlatformVersion(Version.parse("4.2.1"));
        description.setLocking(locking);
        description.setDomainClassDescriptions(List.of(entities));
        description.setAssociationDescriptions(links);
        dependencies.forEach(id -> description.addDependency(id, Dependency.withCoordinates("com.example", id)));
        return new ProjectAssetTester().withIndentingWriterFactory()
                .withBean(InitializrMetadata.class, () -> InitializrMetadataTestBuilder.withDefaults().build())
                .withConfiguration(SourceCodeProjectGenerationConfiguration.class, JavaProjectGenerationConfiguration.class,
                        BuildProjectGenerationConfiguration.class, MavenProjectGenerationConfiguration.class, GraphQlProjectGenerationConfiguration.class)
                .withDirectory(this.directory)
                .generate(description);
    }

    private static DomainClassDescription entity(String name, FieldDescription... fields) {
        DomainClassDescription entity = new DomainClassDescription(name, List.of(fields), false, false, false);
        entity.setGenerateGraphQlController(true);
        return entity;
    }

    private static FieldDescription field(String name, String type) {
        return new FieldDescription(name, type);
    }

    private static FieldDescription key(String name, String type) {
        FieldDescription field = new FieldDescription(name, type);
        field.setPrimaryKey(true);
        return field;
    }

}
