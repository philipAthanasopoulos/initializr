package io.spring.initializr.generator.spring.code.java;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.samskivert.mustache.Escapers;
import io.spring.initializr.generator.io.template.MustacheTemplateRenderer;
import io.spring.initializr.generator.language.SourceStructure;
import io.spring.initializr.generator.project.CssLibrary;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.Frontend;
import io.spring.initializr.generator.project.Logo;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.contributor.ProjectContributor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the pages of the entities: templates for Thymeleaf, or a front end with React or Vue.
 */
class FrontendContributor implements ProjectContributor {

    private static final String TEMPLATES = "frontend/";

    private final ProjectDescription description;
    private final MustacheTemplateRenderer renderer;
    private final Theme theme;
    private final List<EntityPages> entities;
    private final boolean yesNo;

    FrontendContributor(ProjectDescription description, MustacheTemplateRenderer renderer) {
        this.description = description;
        this.renderer = renderer;
        this.theme = new Theme(description.getPalette());
        this.entities = description.getDomainClassDescriptions().stream().filter(DomainClassDescription::isGenerateFrontendController)
                .map(entity -> new EntityPages(description, entity)).toList();
        this.yesNo = this.entities.stream().anyMatch(EntityPages::isYesNo);
    }

    @Override
    public void contribute(Path projectRoot) throws IOException {
        Map<String, Object> model = getModel();
        switch (this.description.getFrontend()) {
            case THYMELEAF -> writeTemplates(projectRoot, model);
            case REACT -> writeFrontend(projectRoot, model, "react", ".jsx",
                    List.of("main.jsx", "router.jsx", "components/Layout.jsx", "components/ErrorPage.jsx", "components/DeleteButton.jsx", "components/Field.jsx", "pages/Home.jsx"));
            case VUE -> writeFrontend(projectRoot, model, "vue", ".vue",
                    List.of("main.js", "router.js", "error.js", "App.vue", "components/DeleteButton.vue", "components/Field.vue", "pages/Home.vue", "pages/NotFound.vue"));
        }
    }

    private void writeTemplates(Path projectRoot, Map<String, Object> model) throws IOException {
        Path resources = projectRoot.resolve("src/main/resources");
        for (String file : List.of("layout.html", "index.html", "error.html")) {
            write(resources.resolve("templates/" + file), "thymeleaf/" + file, model);
        }
        for (EntityPages entity : this.entities) {
            model.put("entity", entity);
            for (String file : List.of("list.html", "view.html", "add.html", "edit.html")) {
                write(resources.resolve("templates/" + entity.getFolder() + "/" + file), "thymeleaf/entity/" + file, model);
            }
        }
        writeText(resources.resolve("static/css/theme.css"), this.theme.toString());
        writeLogo(resources.resolve("static"));
        if (isTailwind()) {
            // Made from tailwind.css, so that the pages also have their styles without Node.js
            copy("css/tailwind.min.css", resources.resolve("static/css/app.css"));
            write(projectRoot.resolve("src/main/tailwind/app.css"), "css/tailwind.css", Map.of("source", " source('../resources/templates')"));
            write(projectRoot.resolve("package.json"), "thymeleaf/package.json", model);
        } else {
            copy("css/bootstrap.css", resources.resolve("static/css/app.css"));
        }
    }

    private void writeFrontend(Path projectRoot, Map<String, Object> model, String framework, String extension, List<String> files) throws IOException {
        Path frontend = projectRoot.resolve("frontend");
        for (String file : List.of("package.json", "vite.config.js", "index.html", "src/menu.js", "src/api.js")) {
            write(frontend.resolve(file), "browser/" + file, model);
        }
        for (String file : files) {
            write(frontend.resolve("src/" + file), framework + "/src/" + file, model);
        }
        if (this.yesNo) {
            write(frontend.resolve("src/components/YesNo" + extension), framework + "/src/components/YesNo" + extension, model);
        }
        for (EntityPages entity : this.entities) {
            model.put("entity", entity);
            for (String page : List.of("List", "Details", "Form")) {
                write(frontend.resolve("src/pages/" + entity.getFolder() + "/" + entity.getClassName() + page + extension),
                        framework + "/entity/" + page + extension, model);
            }
        }
        writeText(frontend.resolve("src/theme.css"), this.theme.toString());
        writeLogo(frontend.resolve("public"));
        if (isTailwind()) {
            write(frontend.resolve("src/app.css"), "css/tailwind.css", Map.of("source", ""));
        } else {
            copy("css/bootstrap.css", frontend.resolve("src/app.css"));
        }
        SourceStructure source = this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage());
        write(source.createSourceFile(this.description.getPackageName() + ".config", "FrontendRoutes"), "browser/FrontendRoutes.java", model);
    }

    private Map<String, Object> getModel() throws IOException {
        Frontend frontend = this.description.getFrontend();
        Map<String, Object> model = new HashMap<>();
        model.put("react", frontend == Frontend.REACT);
        model.put("vue", frontend == Frontend.VUE);
        model.put("tailwind", isTailwind());
        model.put("bootstrap", !isTailwind());
        model.put("darkBootstrap", !isTailwind() && this.theme.isDark());
        model.put("css", readClassNames());
        model.put("packageName", this.description.getPackageName() + ".config");
        model.put("title", escape(getTitle(this.description.getName())));
        if (StringUtils.hasText(this.description.getDescription())) {
            model.put("intro", escape(this.description.getDescription()));
        }
        Logo logo = this.description.getLogo();
        if (logo != null) {
            model.put("logo", nameOf(logo));
        }
        model.put("entities", this.entities);
        return model;
    }

    private boolean isTailwind() {
        return this.description.getCssLibrary() == CssLibrary.TAILWIND;
    }

    // Each part of the pages has the same name in both libraries
    private Map<?, ?> readClassNames() throws IOException {
        try (InputStream json = read(isTailwind() ? "css/tailwind.json" : "css/bootstrap.json")) {
            return new ObjectMapper().readValue(json, Map.class);
        }
    }

    /**
     * Return the name of the project for people, like "My shop" for "my-shop".
     */
    static String getTitle(String name) {
        return StringUtils.capitalize((StringUtils.hasText(name) ? name : "demo").replaceAll("[-_]+", " ").trim());
    }

    // Also what Thymeleaf, React and Vue would take for code
    private static String escape(String text) {
        return Escapers.HTML.escape(text).replace("{", "&#123;").replace("}", "&#125;").replace("[", "&#91;");
    }

    private static String nameOf(Logo logo) {
        return "logo." + logo.extension();
    }

    private void writeLogo(Path directory) throws IOException {
        Logo logo = this.description.getLogo();
        if (logo != null) {
            Files.write(Files.createDirectories(directory).resolve(nameOf(logo)), logo.content());
        }
    }

    private void write(Path file, String template, Map<String, ?> model) throws IOException {
        // A part of the pages can do without a class
        writeText(file, this.renderer.render(TEMPLATES + template, model).replace(" class=\"\"", "").replace(" className=\"\"", ""));
    }

    private static void writeText(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private static void copy(String resource, Path file) throws IOException {
        try (InputStream content = read(resource)) {
            writeText(file, new String(content.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static InputStream read(String resource) throws IOException {
        return new ClassPathResource("templates/" + TEMPLATES + resource).getInputStream();
    }

}
