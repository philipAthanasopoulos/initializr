package io.spring.initializr.generator.project;

import org.springframework.util.StringUtils;

public class AssociationDescription {
    private String firstClassName;
    private String secondClassName;
    private AssociationType associationType;

    public AssociationDescription(){}

    public AssociationDescription(String firstClassName, String secondClassName, AssociationType associationType) {
        this.firstClassName = firstClassName;
        this.secondClassName = secondClassName;
        this.associationType = associationType;
    }

    public String getFirstClassName() {
        return firstClassName;
    }

    public void setFirstClassName(String firstClassName) {
        this.firstClassName = firstClassName;
    }

    public String getSecondClassName() {
        return secondClassName;
    }

    public void setSecondClassName(String secondClassName) {
        this.secondClassName = secondClassName;
    }

    public AssociationType getAssociationType() {
        return associationType;
    }

    public void setAssociationType(AssociationType associationType) {
        this.associationType = associationType;
    }

    /**
     * Return the entity that has the key of the other one, or of many others.
     */
    public String getOwner() {
        return (associationType == AssociationType.ONE_TO_MANY) ? secondClassName : firstClassName;
    }

    /**
     * Return the name of that key where the entity is sent or shown, like {@code authorId} or {@code categoryIds}.
     */
    public String getKeyName() {
        return keyNameOf((associationType == AssociationType.ONE_TO_MANY) ? firstClassName : secondClassName,
                associationType == AssociationType.MANY_TO_MANY);
    }

    public static String keyNameOf(String className, boolean many) {
        return StringUtils.uncapitalize(className) + (many ? "Ids" : "Id");
    }

    /**
     * Keeps requests with the old, misspelled name working.
     * @deprecated in favor of {@link #setAssociationType(AssociationType)}
     */
    @Deprecated
    public void setAssotiationType(AssociationType associationType) {
        this.associationType = associationType;
    }
}
