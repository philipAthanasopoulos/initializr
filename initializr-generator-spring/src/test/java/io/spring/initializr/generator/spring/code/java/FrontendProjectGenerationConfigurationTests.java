package io.spring.initializr.generator.spring.code.java;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.spring.initializr.generator.buildsystem.maven.MavenBuildSystem;
import io.spring.initializr.generator.io.template.MustacheTemplateRenderer;
import io.spring.initializr.generator.language.java.JavaLanguage;
import io.spring.initializr.generator.project.CssLibrary;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.DtoDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.Frontend;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.Logo;
import io.spring.initializr.generator.project.MutableProjectDescription;
import io.spring.initializr.generator.spring.build.BuildProjectGenerationConfiguration;
import io.spring.initializr.generator.spring.build.maven.MavenProjectGenerationConfiguration;
import io.spring.initializr.generator.spring.code.SourceCodeProjectGenerationConfiguration;
import io.spring.initializr.generator.spring.documentation.HelpDocumentProjectGenerationConfiguration;
import io.spring.initializr.generator.spring.properties.ApplicationPropertiesProjectGenerationConfiguration;
import io.spring.initializr.generator.spring.scm.git.GitProjectGenerationConfiguration;
import io.spring.initializr.generator.test.InitializrMetadataTestBuilder;
import io.spring.initializr.generator.test.project.ProjectAssetTester;
import io.spring.initializr.generator.test.project.ProjectStructure;
import io.spring.initializr.generator.version.Version;
import io.spring.initializr.metadata.InitializrMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link FrontendProjectGenerationConfiguration}.
 */
class FrontendProjectGenerationConfigurationTests {

    private static final String TEMPLATES = "src/main/resources/templates/";
    private static final String PROPERTIES = "src/main/resources/application.properties";

    @TempDir
    Path directory;

    private MutableProjectDescription description;

    @BeforeEach
    void setup() {
        this.description = new MutableProjectDescription();
        this.description.setLanguage(new JavaLanguage());
        this.description.setBuildSystem(new MavenBuildSystem());
        this.description.setPlatformVersion(Version.parse("4.2.1"));
        this.description.setName("my-shop");
    }

    @ParameterizedTest
    @EnumSource(Frontend.class)
    void projectWithoutPagesHasNothingOfThem(Frontend frontend) {
        DomainClassDescription book = entity("Book", field("id", "Long"));
        book.setGenerateFrontendController(false);
        ProjectStructure project = generate(frontend, CssLibrary.TAILWIND, book);
        assertThat(project).doesNotContainDirectories("frontend", TEMPLATES, "src/main/resources/static", "src/main/java/com/example/demo/config");
        for (String file : List.of("pom.xml", "HELP.md", ".gitignore", PROPERTIES)) {
            assertThat(project).textFile(file).doesNotContain("thymeleaf", "webjars", "node", "spring.mvc");
        }
    }

    @Test
    void thymeleafPagesAreForEachEntityThatAsksForThem() {
        DomainClassDescription hidden = entity("Secret", field("id", "Long"));
        hidden.setGenerateFrontendController(false);
        ProjectStructure project = generate(Frontend.THYMELEAF, CssLibrary.TAILWIND, hidden,
                entity("OrderItem", field("id", "Long"), field("giftNote", "String"), field("rush", "Boolean")));
        assertThat(project).containsFiles(TEMPLATES + "index.html", TEMPLATES + "error.html", TEMPLATES + "orderitem/list.html",
                TEMPLATES + "orderitem/view.html", TEMPLATES + "orderitem/add.html", TEMPLATES + "orderitem/edit.html",
                "src/main/resources/static/css/theme.css", "src/main/resources/static/css/app.css", "src/main/tailwind/app.css", "package.json");
        assertThat(project).doesNotContainDirectories(TEMPLATES + "secret", "frontend");
        assertThat(project).textFile(TEMPLATES + "layout.html")
                .contains("th:href=\"@{/orderitems}\" th:aria-current=\"${pagePath == 'orderitems'} ? 'page'\">Order items</a>", "th:href=\"@{/}\">My shop</a>")
                // Without it, htmx gets the errors as JSON
                .contains("hx-headers='{\"Accept\": \"text/html\"}'")
                // No field can have these names
                .contains("\"select\": \"#error-text\", \"target\": \"#error-box\"", "<div id=\"error-box\"")
                .doesNotContain("ecret");
        assertThat(project).textFile(TEMPLATES + "error.html").contains("<p id=\"error-text\"");
        assertThat(project).textFile(TEMPLATES + "orderitem/edit.html")
                .contains("th:action=\"@{/orderitems/edit/{id}(id=${orderitem.id})}\" th:object=\"${orderitem}\"",
                        "<label class=\"mb-1.5 block font-medium\" for=\"giftNote\">Gift note</label>",
                        "<input class=\"input\" type=\"text\" th:field=\"*{giftNote}\" />", "type=\"checkbox\" id=\"rush\" th:field=\"*{rush}\"")
                .doesNotContain("*{id}", "version", "<%");
    }

    @Test
    void thymeleafPagesHaveTheirDependenciesAndSettings() {
        ProjectStructure project = generate(Frontend.THYMELEAF, CssLibrary.BOOTSTRAP,
                entity("Event", field("id", "Long"), field("day", "LocalDate"), field("opens", "LocalTime"), field("starts", "LocalDateTime")));
        assertThat(project).textFile("pom.xml").contains("spring-boot-starter-thymeleaf", "webjars-locator-lite", "<artifactId>htmx.org</artifactId>",
                "<artifactId>bootstrap</artifactId>");
        assertThat(project).textFile(PROPERTIES).contains("spring.mvc.format.date=iso", "spring.mvc.format.time=HH:mm[:ss]",
                "spring.mvc.format.date-time=yyyy-MM-dd'T'HH:mm[:ss]");
        assertThat(project).textFile("HELP.md").contains("### The pages").doesNotContain("npm");
        assertThat(project).doesNotContainFiles("package.json");
    }

    @Test
    void thymeleafPagesKeepTheTimeOfADate() {
        FieldDescription[] fields = { field("id", "Long"), new FieldDescription("sold", "java.util.Date"), field("printed", "ZonedDateTime") };
        DomainClassDescription book = entity("Book", fields);
        book.setDtos(List.of(new DtoDescription()));
        String format = "@DateTimeFormat(iso = ISO.DATE_TIME)";
        ProjectStructure project = generate(Frontend.THYMELEAF, CssLibrary.TAILWIND, book);
        assertThat(project).textFile("src/main/java/com/example/demo/domain/Book.java")
                .contains("import org.springframework.format.annotation.DateTimeFormat.ISO;", format + "\n    private Date sold;", format + "\n    private ZonedDateTime printed;");
        assertThat(project).textFile("src/main/java/com/example/demo/dtos/BookDto.java").contains(format + " Date sold,", format + " ZonedDateTime printed");
    }

    @Test
    void entityWithTheNameOfAThymeleafVariableGetsAnotherOne() {
        ProjectStructure project = generate(Frontend.THYMELEAF, CssLibrary.TAILWIND, entity("Session", field("id", "Long")));
        assertThat(project).textFile(TEMPLATES + "session/view.html").contains("${sessionRecord.id}").doesNotContain("${session.");
        assertThat(project).textFile("src/main/java/com/example/demo/controllers/web/SessionWebController.java")
                .contains("\"sessionRecord\"").doesNotContain("\"session\"");
    }

    @Test
    void reactPagesUseTheRestControllers() {
        this.description.setLocking(LockingType.OPTIMISTIC);
        ProjectStructure project = generate(Frontend.REACT, CssLibrary.TAILWIND,
                entity("OrderItem", field("id", "Long"), field("giftNote", "String"), field("orderedAt", "LocalDateTime"), field("rush", "Boolean")));
        assertThat(project).containsFiles("frontend/src/pages/orderitem/OrderItemList.jsx", "frontend/src/pages/orderitem/OrderItemDetails.jsx",
                "frontend/src/components/YesNo.jsx", "frontend/src/app.css", "frontend/src/theme.css", "frontend/vite.config.js", "frontend/index.html");
        assertThat(project).doesNotContainDirectories(TEMPLATES, "src/main/java/com/example/demo/controllers/web");
        assertThat(project).textFile("frontend/src/menu.js").contains("{ path: '/orderitems', items: 'Order items', item: 'order item' }");
        assertThat(project).textFile("frontend/src/pages/orderitem/OrderItemForm.jsx").contains("export default function OrderItemForm()",
                "      rush: form.has('rush'),", "<Field name=\"giftNote\" label=\"Gift note\" value={record.giftNote} />",
                "<Field name=\"orderedAt\" label=\"Ordered at\" type=\"datetime-local\" step=\"any\" value={record.orderedAt?.slice(0, 19)} />",
                "name=\"version\" value={record.version}");
        assertThat(project).textFile("src/main/java/com/example/demo/config/FrontendRoutes.java")
                .contains("package com.example.demo.config;", "List.of(\"/orderitems/**\")");
        assertThat(project).textFile("pom.xml").doesNotContain("thymeleaf", "webjars");
        assertThat(project).textFile(PROPERTIES).contains("spring.mvc.problemdetails.enabled=true");
        assertThat(project).textFile(".gitignore").contains("node_modules/", "/src/main/resources/static/");
        assertThat(project).textFile("HELP.md").contains("npm run build", "React");
    }

    @Test
    void vuePagesUseTheRestControllers() {
        ProjectStructure project = generate(Frontend.VUE, CssLibrary.BOOTSTRAP,
                entity("Book", key("isbn", "String"), field("title", "String"), field("rare", "Boolean")));
        assertThat(project).containsFiles("frontend/src/App.vue", "frontend/src/pages/book/BookDetails.vue", "frontend/src/components/YesNo.vue");
        assertThat(project).textFile("frontend/package.json").contains("\"vue\"", "\"bootstrap\"").doesNotContain("react", "tailwind");
        assertThat(project).textFile("frontend/src/pages/book/BookForm.vue").contains("ref(id ? null : { rare: false })",
                // The key is typed in once
                "<Field v-if=\"!id\" v-model=\"form.isbn\" name=\"isbn\" label=\"Isbn\" />", "<Field v-model=\"form.title\" name=\"title\" label=\"Title\" />");
        assertThat(project).textFile("frontend/src/pages/book/BookList.vue").contains("`/books/${encodeURIComponent(record.isbn)}`");
    }

    @Test
    void pagesShowAndAskForWhatIsInTheDtos() {
        DomainClassDescription user = entity("User", field("id", "Long"), field("name", "String"), field("password", "String"), field("created", "Instant"));
        user.setDtos(List.of(dto(DtoDescription.Use.RECEIVED, "name", "password"), dto(DtoDescription.Use.RETURNED, "id", "name", "created")));
        ProjectStructure project = generate(Frontend.THYMELEAF, CssLibrary.TAILWIND, user);
        assertThat(project).textFile(TEMPLATES + "user/view.html").contains("${user.created}").doesNotContain("password");
        assertThat(project).textFile(TEMPLATES + "user/add.html").contains("*{name}", "*{password}").doesNotContain("created");
        // It would seem empty there, and saving would keep it that way
        assertThat(project).textFile(TEMPLATES + "user/edit.html").contains("*{name}").doesNotContain("password", "created");
    }

    @Test
    void pagesUseTheNamesOfJackson2BeforeSpringBoot4() {
        DomainClassDescription point = entity("Point", field("id", "Long"), field("xAxis", "Integer"), field("name", "String"));
        this.description.setPlatformVersion(Version.parse("3.5.9"));
        assertThat(generate(Frontend.REACT, CssLibrary.TAILWIND, point)).textFile("frontend/src/pages/point/PointForm.jsx")
                .contains("<Field name=\"xaxis\" label=\"X axis\" type=\"number\" value={record.xaxis} />", "value={record.name}");
        // Records have no getters
        point.setDtos(List.of(dto(DtoDescription.Use.RETURNED, "id", "xAxis", "name")));
        assertThat(generate(Frontend.REACT, CssLibrary.TAILWIND, point)).textFile("frontend/src/pages/point/PointForm.jsx")
                .contains("<Field name=\"xaxis\" label=\"X axis\" type=\"number\" value={record.xAxis} />");
        point.setDtos(null);
        assertThat(generate(Frontend.THYMELEAF, CssLibrary.TAILWIND, point)).textFile(TEMPLATES + "point/edit.html").contains("*{xAxis}");
        this.description.setPlatformVersion(Version.parse("4.0.0"));
        assertThat(generate(Frontend.REACT, CssLibrary.TAILWIND, point)).textFile("frontend/src/pages/point/PointForm.jsx")
                .contains("name=\"xAxis\"", "value={record.xAxis}");
    }

    @ParameterizedTest
    @EnumSource(Frontend.class)
    void nameAndDescriptionAreNeverTakenForCode(Frontend frontend) {
        this.description.setName("<b> {{x}} ${y} [[z]]");
        this.description.setDescription("\"a\" & 'b'");
        ProjectStructure project = generate(frontend, CssLibrary.TAILWIND, entity("Book", field("id", "Long")));
        String home = switch (frontend) {
            case THYMELEAF -> TEMPLATES + "index.html";
            case REACT -> "frontend/src/pages/Home.jsx";
            case VUE -> "frontend/src/pages/Home.vue";
        };
        assertThat(project).textFile(home).contains("&lt;b&gt; &#123;&#123;x&#125;&#125; $&#123;y&#125; &#91;&#91;z]]", "&quot;a&quot; &amp; &#39;b&#39;")
                .doesNotContain("<b>", "{{x}}", "${y}", "[[z]]");
    }

    @Test
    void logoAndPaletteAreInThePages() {
        this.description.setLogo(new Logo("svg", "<svg/>".getBytes(StandardCharsets.UTF_8)));
        this.description.setPalette(List.of("#0b132b", "#3a506b", "#1c2541"));
        DomainClassDescription book = entity("Book", field("id", "Long"));
        ProjectStructure project = generate(Frontend.THYMELEAF, CssLibrary.BOOTSTRAP, book);
        assertThat(project).textFile("src/main/resources/static/logo.svg").isEqualTo("<svg/>");
        assertThat(project).textFile("src/main/resources/static/css/theme.css").contains("--navbar: #0b132b;", "color-scheme: dark;");
        assertThat(project).textFile(TEMPLATES + "layout.html").contains("data-bs-theme=\"dark\"", "th:src=\"@{/logo.svg}\" alt=\"My shop\" /></a>");
        project = generate(Frontend.VUE, CssLibrary.TAILWIND, book);
        assertThat(project).textFile("frontend/public/logo.svg").isEqualTo("<svg/>");
        assertThat(project).textFile("frontend/src/App.vue").contains("src=\"/logo.svg\" alt=\"My shop\"");
    }

    /**
     * The file is made from the templates by hand, so a new class in them is easily forgotten.
     */
    @Test
    void stylesheetHasEveryTailwindClassOfThePages() throws IOException {
        String css = new ClassPathResource("templates/frontend/css/tailwind.min.css").getContentAsString(StandardCharsets.UTF_8);
        for (JsonNode classes : new ObjectMapper().readTree(new ClassPathResource("templates/frontend/css/tailwind.json").getInputStream())) {
            for (String name : classes.asText().split("\\s+")) {
                assertThat(css).contains("." + name.replaceAll("([^\\w-])", "\\\\$1"));
            }
        }
    }

    private ProjectStructure generate(Frontend frontend, CssLibrary cssLibrary, DomainClassDescription... entities) {
        this.description.setFrontend(frontend);
        this.description.setCssLibrary(cssLibrary);
        this.description.setDomainClassDescriptions(List.of(entities));
        return new ProjectAssetTester().withIndentingWriterFactory()
                .withBean(InitializrMetadata.class, () -> InitializrMetadataTestBuilder.withDefaults().build())
                .withBean(MustacheTemplateRenderer.class, () -> new MustacheTemplateRenderer("classpath:/templates"))
                .withConfiguration(SourceCodeProjectGenerationConfiguration.class, JavaProjectGenerationConfiguration.class, BuildProjectGenerationConfiguration.class,
                        MavenProjectGenerationConfiguration.class, GitProjectGenerationConfiguration.class, HelpDocumentProjectGenerationConfiguration.class,
                        ApplicationPropertiesProjectGenerationConfiguration.class, FrontendProjectGenerationConfiguration.class)
                .withDirectory(this.directory)
                .generate(this.description);
    }

    private static DomainClassDescription entity(String name, FieldDescription... fields) {
        return new DomainClassDescription(name, List.of(fields), true, true, false);
    }

    private static DtoDescription dto(DtoDescription.Use use, String... fields) {
        DtoDescription dto = new DtoDescription();
        dto.setUse(use);
        dto.setFields(List.of(fields));
        return dto;
    }

    private static FieldDescription field(String name, String type) {
        String prefix = switch (type) {
            case "Boolean", "Integer", "Long", "String" -> "java.lang.";
            default -> "java.time.";
        };
        return new FieldDescription(name, prefix + type);
    }

    private static FieldDescription key(String name, String type) {
        FieldDescription field = field(name, type);
        field.setPrimaryKey(true);
        return field;
    }

}
