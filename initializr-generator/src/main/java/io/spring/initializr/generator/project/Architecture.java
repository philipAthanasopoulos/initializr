package io.spring.initializr.generator.project;

/**
 * The layers between a request and the database.
 */
public enum Architecture {

    /**
     * Controllers that use the repositories themselves.
     */
    MVC,

    /**
     * Controllers that call services, which use the repositories.
     */
    LAYERED

}
