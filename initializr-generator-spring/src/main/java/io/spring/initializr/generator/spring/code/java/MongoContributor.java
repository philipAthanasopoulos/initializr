package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.SourceStructure;
import io.spring.initializr.generator.project.AssociationType;
import io.spring.initializr.generator.project.Database;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.contributor.ProjectContributor;
import io.spring.initializr.generator.spring.properties.ApplicationProperties;
import io.spring.initializr.generator.version.Version;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Writes what entities in MongoDB need and Spring Data does not do itself: keys for new records, and a way to store
 * some types.
 */
class MongoContributor implements ProjectContributor {

    private static final String KEYS = """
            package %s;

            import com.mongodb.client.model.Filters;
            import com.mongodb.client.model.FindOneAndUpdateOptions;
            import com.mongodb.client.model.ReturnDocument;
            import com.mongodb.client.model.Updates;
            import java.util.UUID;
            import org.springframework.data.mapping.PersistentPropertyAccessor;
            import org.springframework.data.mongodb.MongoDatabaseFactory;
            import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
            import org.springframework.data.mongodb.core.mapping.MongoPersistentEntity;
            import org.springframework.data.mongodb.core.mapping.MongoPersistentProperty;
            import org.springframework.data.mongodb.core.mapping.event.BeforeConvertCallback;
            import org.springframework.stereotype.Component;
            import org.springframework.util.NumberUtils;

            /**
             * Gives new records a key. MongoDB only makes up keys that are text, so numbers are counted here, for every
             * collection in a record of "sequences".
             */
            @Component
            public class MongoKeys implements BeforeConvertCallback<Object> {

                private final MongoMappingContext context;

                private final MongoDatabaseFactory database;

                public MongoKeys(MongoMappingContext context, MongoDatabaseFactory database) {
                    this.context = context;
                    this.database = database;
                }

                @Override
                public Object onBeforeConvert(Object entity, String collection) {
                    MongoPersistentEntity<?> type = this.context.getRequiredPersistentEntity(entity.getClass());
                    MongoPersistentProperty key = type.getIdProperty();
                    PersistentPropertyAccessor<Object> values = type.getPropertyAccessor(entity);
                    if (key == null || values.getProperty(key) != null) {
                        return entity;
                    }
                    if (key.getType() == UUID.class) {
                        values.setProperty(key, UUID.randomUUID());
                    }
                    else if (Number.class.isAssignableFrom(key.getType())) {
                        values.setProperty(key, NumberUtils.convertNumberToTargetClass(next(collection),
                                key.getType().asSubclass(Number.class)));
                    }
                    return values.getBean();
                }

                private Long next(String collection) {
                    return this.database.getMongoDatabase()
                        .getCollection("sequences")
                        .findOneAndUpdate(Filters.eq(collection), Updates.inc("last", 1L),
                                new FindOneAndUpdateOptions().upsert(true).returnDocument(ReturnDocument.AFTER))
                        .getLong("last");
                }

            }
            """;

    private static final String CONVERTERS = """
            package %s;

            %s
            import org.springframework.context.annotation.Bean;
            import org.springframework.context.annotation.Configuration;
            import org.springframework.data.convert.ConverterBuilder;
            import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
            import org.springframework.data.mongodb.core.convert.MongoCustomConversions.BigDecimalRepresentation;

            /**
             * Stores the types that MongoDB does not have itself.
             */
            @Configuration
            public class MongoConverters {

                @Bean
                public MongoCustomConversions mongoCustomConversions() {
                    return MongoCustomConversions.create((conversions) -> conversions
                        .bigDecimal(BigDecimalRepresentation.DECIMAL128)
            %s);
                }

            }
            """;

    // Without these the application does not start, or a very large number is another one after reading it
    private static final Map<String, String> CONVERTERS_BY_TYPE = Map.of(
            "java.io.File", """
                    ConverterBuilder.writing(File.class, String.class, File::getPath)
                        .andReading(File::new)
                    """,
            "java.time.ZonedDateTime", """
                    ConverterBuilder
                        .writing(ZonedDateTime.class, Date.class, (time) -> Date.from(time.toInstant()))
                        .andReading((date) -> date.toInstant().atZone(ZoneOffset.UTC))
                    """,
            "java.math.BigInteger", """
                    ConverterBuilder.reading(Decimal128.class, BigInteger.class,
                            (number) -> number.bigDecimalValue().toBigInteger())
                    """);

    private static final Map<String, Set<String>> IMPORTS = Map.of(
            "java.io.File", Set.of("java.io.File"),
            "java.time.ZonedDateTime", Set.of("java.time.ZoneOffset", "java.time.ZonedDateTime", "java.util.Date"),
            "java.math.BigInteger", Set.of("java.math.BigInteger", "org.bson.types.Decimal128"));

    private final ProjectDescription description;

    MongoContributor(ProjectDescription description) {
        this.description = description;
    }

    static void customize(ApplicationProperties properties, ProjectDescription description) {
        if (!description.getRequestedDependencies().containsKey(Database.MONGODB.getId())) {
            return;
        }
        String uri = "${MONGODB_URI:mongodb://localhost:27017/" + Database.nameOf(description) + "}";
        Version platformVersion = description.getPlatformVersion();
        if (platformVersion != null && platformVersion.compareTo(Version.parse("4.0.0-M1")) < 0) {
            properties.add("spring.data.mongodb.uri", uri);
            properties.add("spring.data.mongodb.uuid-representation", "standard");
        } else {
            properties.add("spring.mongodb.uri", uri);
            // Without these two, a record with such a field can't be saved
            properties.add("spring.mongodb.representation.uuid", "standard");
            if (getConvertedTypes(description).isEmpty()) {
                properties.add("spring.data.mongodb.representation.big-decimal", "decimal128");
            }
        }
        // For unique fields. And each record of a one to one relationship is only linked once
        List<String> names = getEntities(description).map(DomainClassDescription::getClassName).toList();
        if (getEntities(description).anyMatch(entity -> !entity.getUniqueFields().isEmpty())
                || description.getAssotiationDescriptions().stream().anyMatch(association ->
                association.getAssociationType() == AssociationType.ONE_TO_ONE && names.contains(association.getOwner()))) {
            properties.add("spring.data.mongodb.auto-index-creation", true);
        }
    }

    @Override
    public void contribute(Path projectRoot) throws IOException {
        SourceStructure source = this.description.getBuildSystem().getMainSource(projectRoot, this.description.getLanguage());
        String packageName = this.description.getPackageName() + ".config";
        if (getEntities(this.description).anyMatch(entity -> entity.isPrimaryKeyGenerated()
                && !entity.getPrimaryKeyField().getClassType().equals("java.lang.String"))) {
            Files.writeString(source.createSourceFile(packageName, "MongoKeys"), KEYS.formatted(packageName));
        }
        List<String> types = getConvertedTypes(this.description);
        if (!types.isEmpty()) {
            Set<String> imports = types.stream().flatMap(type -> IMPORTS.get(type).stream()).collect(Collectors.toCollection(TreeSet::new));
            Files.writeString(source.createSourceFile(packageName, "MongoConverters"), CONVERTERS.formatted(packageName,
                    imports.stream().map(name -> "import " + name + ";").collect(Collectors.joining("\n")),
                    types.stream().map(type -> (".registerConverters(" + CONVERTERS_BY_TYPE.get(type) + "    .getConverters())").indent(12).stripTrailing())
                            .collect(Collectors.joining("\n"))));
        }
    }

    private static List<String> getConvertedTypes(ProjectDescription description) {
        return getEntities(description).flatMap(entity -> entity.getFields().stream())
                .map(FieldDescription::getClassType).filter(CONVERTERS_BY_TYPE::containsKey).distinct().sorted().toList();
    }

    private static Stream<DomainClassDescription> getEntities(ProjectDescription description) {
        return description.getDomainClassDescriptions().stream().filter(DomainClassDescription::isInMongo);
    }

}
