package io.spring.initializr.generator.project;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * The databases that a project can choose a version of, called like their dependencies.
 * If a project has more than one with SQL, the first one here counts.
 */
public enum Database {

    // Only versions that still get updates, have a free Docker image and can run on AWS, if
    // the database can. The first one is the default.

    POSTGRESQL("18", "17", "16", "15"),

    MYSQL("9.7", "8.4"),

    MARIADB("12.3", "11.8", "11.4", "10.11"),

    ORACLE("23", "21"),

    SQLSERVER("2025", "2022", "2019", "2017"),

    // The only one without SQL, which can also be next to one of the others
    MONGODB("9.0", "8.3", "8.0", "7.0");

    private final List<String> versions;

    Database(String... versions) {
        this.versions = List.of(versions);
    }

    /**
     * Return the id of the dependency for this database.
     * @return the id of the dependency
     */
    public String getId() {
        return (this == MONGODB) ? "data-mongodb" : name().toLowerCase(Locale.ROOT);
    }

    public List<String> getVersions() {
        return this.versions;
    }

    /**
     * Return the version of this database that the project uses.
     * @param description the description of the project
     * @return the version that was chosen, or the default
     */
    public String getVersion(ProjectDescription description) {
        String version = (this == MONGODB) ? description.getMongodbVersion() : description.getDatabaseVersion();
        return (version != null) ? version : this.versions.get(0);
    }

    /**
     * Return the name that a project gives its own database.
     */
    public static String nameOf(ProjectDescription description) {
        String name = Objects.requireNonNullElse(description.getArtifactId(), "").replaceAll("\\W+", "_");
        return name.isEmpty() ? "demo" : name;
    }

    /**
     * Find the SQL database of a project.
     * @param dependencies the ids of the dependencies of the project
     * @return the database, or {@code null} if there is none with versions
     */
    public static Database findSql(Collection<String> dependencies) {
        return Stream.of(values())
            .filter((database) -> database != MONGODB && dependencies.contains(database.getId()))
            .findFirst()
            .orElse(null);
    }

}
