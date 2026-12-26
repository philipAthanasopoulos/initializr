package io.spring.initializr.generator.project;

/**
 * How an SQL database counts up the ids of new records.
 */
public enum IdStrategy {

    /**
     * Hibernate chooses what fits the database.
     */
    AUTO,

    /**
     * The column of the id counts up itself.
     */
    IDENTITY,

    /**
     * Every table has a sequence next to it, which hands out the numbers.
     */
    SEQUENCE

}
