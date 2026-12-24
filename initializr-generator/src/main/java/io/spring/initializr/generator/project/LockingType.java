package io.spring.initializr.generator.project;

/**
 * How the generated services handle two changes to the same record at the same time.
 */
public enum LockingType {

    /**
     * The last change wins.
     */
    NONE,

    /**
     * A change is refused if the record has changed since it was read.
     */
    OPTIMISTIC,

    /**
     * A change waits until the one before it is done.
     */
    PESSIMISTIC

}
