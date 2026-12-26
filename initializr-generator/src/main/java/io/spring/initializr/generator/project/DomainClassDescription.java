package io.spring.initializr.generator.project;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public class DomainClassDescription {

    // The types that a new value can be made up for
    private static final Set<String> GENERATED_KEYS = Set.of("java.lang.Long", "java.lang.Integer", "java.lang.Short",
            "java.math.BigInteger", "java.util.UUID");

    private String className;
    private List<FieldDescription> fields;
    private boolean generateRestController;
    private boolean generateFrontendController;
    private boolean generateGraphQlController;
    private boolean useLombok;
    private Set<McpOperation> mcpOperations = EnumSet.allOf(McpOperation.class);
    private List<DtoDescription> dtos = List.of();
    private Database database;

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
     * Return the records that the controllers receive and return instead of this entity.
     */
    public List<DtoDescription> getDtos() {
        return dtos;
    }

    public void setDtos(List<DtoDescription> dtos) {
        this.dtos = (dtos != null) ? dtos : List.of();
    }

    /**
     * Return the DTO that the controllers receive, or {@code null} if they receive the entity.
     */
    public DtoDescription getReceivedDto() {
        return dtos.stream().filter(dto -> dto.getUse() != DtoDescription.Use.RETURNED).findFirst().orElse(null);
    }

    /**
     * Return the DTO that the controllers return, or {@code null} if they return the entity.
     */
    public DtoDescription getReturnedDto() {
        return dtos.stream().filter(dto -> dto.getUse() != DtoDescription.Use.RECEIVED).findFirst().orElse(null);
    }

    /**
     * Return the database that has the records of this entity, or {@code null} for the SQL database of the project.
     */
    public Database getDatabase() {
        return database;
    }

    public void setDatabase(Database database) {
        this.database = database;
    }

    public boolean isInMongo() {
        return database == Database.MONGODB;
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
     * Return the fields, next to the primary key, of which no two records can have the same value.
     */
    public List<FieldDescription> getUniqueFields() {
        FieldDescription key = getPrimaryKeyField();
        return fields.stream().filter(field -> field.isUnique() && field != key).toList();
    }

    /**
     * Return whether the primary key is generated. The others come with the record, like an ISBN.
     */
    public boolean isPrimaryKeyGenerated() {
        FieldDescription key = getPrimaryKeyField();
        // The keys that MongoDB makes up itself are text. With another name it is one like an ISBN
        return GENERATED_KEYS.contains(key.getClassType())
                || (isInMongo() && key.getClassType().equals("java.lang.String") && key.getFieldName().equals("id"));
    }
}
