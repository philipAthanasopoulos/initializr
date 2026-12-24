package io.spring.initializr.generator.project;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public class DomainClassDescription {

    // The types that JPA can make up a new value for
    private static final Set<String> GENERATED_KEYS = Set.of("java.lang.Long", "java.lang.Integer", "java.lang.Short",
            "java.math.BigInteger", "java.util.UUID");

    private String className;
    private List<FieldDescription> fields;
    private boolean generateRestController;
    private boolean generateFrontendController;
    private boolean generateGraphQlController;
    private boolean useLombok;
    private Set<McpOperation> mcpOperations = EnumSet.allOf(McpOperation.class);

    public DomainClassDescription() {
    }


    public DomainClassDescription(String className, List<FieldDescription> fields, boolean generateRestController, boolean generateFrontendController, boolean useLombok) {
        this.className = className;
        this.fields = fields;
        this.generateRestController = generateRestController;
        this.generateFrontendController = generateFrontendController;
        this.useLombok = useLombok;
    }

    public String getClassName() {
        return className;
    }

    public void setClassName(String className) {
        this.className = className;
    }

    public List<FieldDescription> getFields() {
        return fields;
    }

    public void setFields(List<FieldDescription> fields) {
        this.fields = fields;
    }

    public boolean isGenerateRestController() {
        return generateRestController;
    }

    public void setGenerateRestController(boolean generateRestController) {
        this.generateRestController = generateRestController;
    }

    public boolean isGenerateFrontendController() {
        return generateFrontendController;
    }

    public void setGenerateFrontendController(boolean generateFrontendController) {
        this.generateFrontendController = generateFrontendController;
    }

    public boolean isGenerateGraphQlController() {
        return generateGraphQlController;
    }

    public void setGenerateGraphQlController(boolean generateGraphQlController) {
        this.generateGraphQlController = generateGraphQlController;
    }

    /**
     * Return whether this entity has a controller of any kind. Only then does it get a service.
     */
    public boolean hasController() {
        return generateRestController || generateFrontendController || generateGraphQlController;
    }

    public boolean isUseLombok() {
        return useLombok;
    }

    public void setUseLombok(boolean useLombok) {
        this.useLombok = useLombok;
    }

    /**
     * Return what the MCP server of the project, if it has one, offers for this entity.
     */
    public Set<McpOperation> getMcpOperations() {
        return mcpOperations;
    }

    public void setMcpOperations(Set<McpOperation> mcpOperations) {
        this.mcpOperations = (mcpOperations != null) ? mcpOperations : EnumSet.allOf(McpOperation.class);
    }

    /**
     * Return the field that is marked as the primary key, or else the one called "id".
     */
    public FieldDescription getPrimaryKeyField() {
        return fields.stream().filter(FieldDescription::isPrimaryKey).findFirst()
                .or(() -> fields.stream().filter(field -> "id".equals(field.getFieldName())).findFirst())
                .orElseThrow(() -> new IllegalStateException("Entity '" + className + "' has no primary key"));
    }

    /**
     * Return whether the primary key is generated. The others come with the record, like an ISBN.
     */
    public boolean isPrimaryKeyGenerated() {
        return GENERATED_KEYS.contains(getPrimaryKeyField().getClassType());
    }
}
