package io.spring.initializr.generator.project;

/**
 * The way the classes of the entities are divided over packages.
 */
public enum PackageStructure {

    /**
     * A package for every kind of class, like {@code services}, with those of all entities.
     */
    BY_LAYER,

    /**
     * A package for every entity, like {@code user}, with all of its classes.
     */
    BY_ENTITY

}
