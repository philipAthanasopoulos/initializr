package io.spring.initializr.generator.project;

/**
 * What the pages of the entities are made with.
 */
public enum Frontend {

    /**
     * Thymeleaf makes them on the server, and htmx loads them without a full reload.
     */
    THYMELEAF,

    /**
     * React makes them in the browser, from what the REST controllers return.
     */
    REACT,

    /**
     * Vue makes them in the browser, from what the REST controllers return.
     */
    VUE;

    public boolean isInBrowser() {
        return this != THYMELEAF;
    }

}
