package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.project.AssociationDescription;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

import static org.atteo.evo.inflector.English.plural;

/**
 * The field that an association adds to one of its entities.
 *
 * @param name     the name of the field
 * @param type     the entity at the other end
 * @param many     whether there are many of them
 * @param relation the name of the JPA annotation
 * @param mappedBy the field that owns the association, or {@code null} if it is this one
 */
record AssociationField(String name, String type, boolean many, String relation, String mappedBy) {

    static List<AssociationField> of(String className, List<AssociationDescription> associations) {
        List<AssociationField> fields = new ArrayList<>();
        for (AssociationDescription association : associations) {
            String first = association.getFirstClassName();
            String second = association.getSecondClassName();
            boolean manyFirst = association.getAssociationType().name().startsWith("MANY");
            boolean manySecond = association.getAssociationType().name().endsWith("MANY");
            String toFirst = nameOf(first, manyFirst);
            String toSecond = nameOf(second, manySecond);
            // The foreign key is at the "many", or else in the first class
            boolean firstOwns = manyFirst || !manySecond;
            if (className.equals(first)) {
                fields.add(new AssociationField(toSecond, second, manySecond, relation(manyFirst, manySecond), firstOwns ? null : toFirst));
            }
            // Not an "else", because an entity can be linked to itself
            if (className.equals(second)) {
                fields.add(new AssociationField(toFirst, first, manyFirst, relation(manySecond, manyFirst), firstOwns ? toSecond : null));
            }
        }
        return fields;
    }

    boolean isOwner() {
        return this.mappedBy == null;
    }

    /**
     * Return the name of the foreign key, written as Spring Boot writes column names.
     */
    String joinColumn() {
        return this.name.replaceAll("([a-z\\d])([A-Z])(?=[a-z\\d])", "$1_$2").toLowerCase() + "_id";
    }

    private static String nameOf(String className, boolean many) {
        String name = StringUtils.uncapitalize(className);
        return many ? plural(name) : name;
    }

    private static String relation(boolean many, boolean toMany) {
        return (many ? "Many" : "One") + "To" + (toMany ? "Many" : "One");
    }
}
