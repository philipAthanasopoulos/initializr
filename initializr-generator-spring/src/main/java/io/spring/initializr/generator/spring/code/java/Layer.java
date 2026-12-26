package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.project.PackageStructure;
import io.spring.initializr.generator.project.ProjectDescription;

import java.util.Locale;

/**
 * The kinds of classes that an entity gets, and the package that each of them is in.
 */
enum Layer {

    DOMAIN("domain", ""),

    REPOSITORY("repositories", "Repository"),

    SERVICE("services", "Service"),

    REST_CONTROLLER("controllers.api", "Controller"),

    WEB_CONTROLLER("controllers.web", "WebController"),

    GRAPHQL_CONTROLLER("controllers.graphql", "GraphQlController"),

    MCP_SERVICE("mcpServices", "McpService"),

    // These have a name of their own
    DTO("dtos", "");

    private final String packageName;
    private final String suffix;

    Layer(String packageName, String suffix) {
        this.packageName = packageName;
        this.suffix = suffix;
    }

    String packageOf(ProjectDescription description, String entity) {
        return description.getPackageName() + "."
                + (isByEntity(description) ? entity.toLowerCase(Locale.ROOT) : this.packageName);
    }

    String nameOf(String entity) {
        return entity + this.suffix;
    }

    String typeOf(ProjectDescription description, String entity) {
        return packageOf(description, entity) + "." + nameOf(entity);
    }

    static boolean isByEntity(ProjectDescription description) {
        return description.getPackageStructure() == PackageStructure.BY_ENTITY;
    }

}
