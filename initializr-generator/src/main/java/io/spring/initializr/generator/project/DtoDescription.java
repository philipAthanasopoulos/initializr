package io.spring.initializr.generator.project;

import java.util.List;

/**
 * A record that the controllers of an entity receive or return in its place.
 */
public class DtoDescription {

    /**
     * What the controllers do with a DTO.
     */
    public enum Use {

        RECEIVED("Request"), RETURNED("Response"), BOTH("Dto");

        private final String suffix;

        Use(String suffix) {
            this.suffix = suffix;
        }

    }

    private String name;
    private Use use = Use.BOTH;
    private List<String> fields;

    public DtoDescription() {
    }

    public DtoDescription(String name, Use use, List<String> fields) {
        this.name = name;
        this.use = use;
        this.fields = fields;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    /**
     * Return the name of this DTO of an entity, which is made up if it has none.
     */
    public String getName(String className) {
        return (name != null) ? name : className + use.suffix;
    }

    public Use getUse() {
        return use;
    }

    public void setUse(Use use) {
        this.use = (use != null) ? use : Use.BOTH;
    }

    /**
     * Return the names of the fields of the entity that are in this DTO, with links to other entities as
     * {@code authorId} or {@code categoryIds}, or {@code null} if all of them are.
     */
    public List<String> getFields() {
        return fields;
    }

    public void setFields(List<String> fields) {
        this.fields = fields;
    }

}
