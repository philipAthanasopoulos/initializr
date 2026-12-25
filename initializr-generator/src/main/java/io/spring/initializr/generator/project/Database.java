package io.spring.initializr.generator.project;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * The databases that a project can choose a version of, called like their dependencies.
 * If a project has more than one, the first one here counts.
 */
public enum Database {

    // Only versions that still get updates, have a free Docker image and can run on AWS, if
    // the database can. The first one is the default.

    POSTGRESQL("18", "17", "16", "15"),

    MYSQL("9.7", "8.4"),

    MARIADB("12.3", "11.8", "11.4", "10.11"),

    ORACLE("23", "21"),

    SQLSERVER("2025", "2022", "2019", "2017");

    private final List<String> versions;

    Database(String... versions) {
        this.versions = List.of(versions);
    }

    /**
     * Return the id of the dependency for this database.
     * @return the id of the dependency
     */
    public String getId() {
        return name().toLowerCase(Locale.ROOT);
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
        return (description.getDatabaseVersion() != null) ? description.getDatabaseVersion() : this.versions.get(0);
    }

    /**
     * Find the database of a project.
     * @param dependencies the ids of the dependencies of the project
     * @return the database, or {@code null} if there is none with versions
     */
    public static Database find(Collection<String> dependencies) {
        return Stream.of(values())
            .filter((database) -> dependencies.contains(database.getId()))
            .findFirst()
            .orElse(null);
    }

}
