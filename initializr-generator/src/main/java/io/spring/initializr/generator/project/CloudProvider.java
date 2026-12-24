package io.spring.initializr.generator.project;

import java.util.List;

/**
 * The cloud that the generated Terraform files set the project up in.
 */
public enum CloudProvider {

    /**
     * No Terraform files.
     */
    NONE,

    /**
     * Amazon Web Services.
     */
    AWS("postgresql", "mysql", "mariadb");

    private final List<String> databases;

    CloudProvider(String... databases) {
        this.databases = List.of(databases);
    }

    /**
     * Return the ids of the dependencies for the databases that can be set up, of which the
     * project needs one.
     * @return the ids of the dependencies
     */
    public List<String> getDatabases() {
        return this.databases;
    }

}
