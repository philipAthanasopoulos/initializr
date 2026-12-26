package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.language.AnnotationContainer;
import io.spring.initializr.generator.language.ClassName;
import io.spring.initializr.generator.language.CodeBlock;
import io.spring.initializr.generator.language.Parameter;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.Frontend;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.ProjectDescription;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.atteo.evo.inflector.English.plural;

/**
 * What the pages of an entity are called and what they show, for the templates of the pages. The previews of
 * start.spring.io have the same words and addresses.
 */
class EntityPages {

    // Thymeleaf has variables of its own with these names
    private static final Set<String> THYMELEAF_VARIABLES = Set.of("application", "param", "session");
    private static final Set<String> TIMES_WITH_ZONE = Set.of("java.time.ZonedDateTime", "java.util.Date");
    private static final Set<String> INTEGERS = Set.of("BigInteger", "Byte", "Integer", "Long", "Short");
    private static final Set<String> DECIMALS = Set.of("BigDecimal", "Double", "Float");

    private final DomainClassDescription entity;
    private final boolean inBrowser;
    private final boolean versioned;
    private final Payload returned;
    private final List<Field> shown;
    private final List<Field> added;

    EntityPages(ProjectDescription description, DomainClassDescription entity) {
        this.entity = entity;
        this.inBrowser = description.getFrontend().isInBrowser();
        this.versioned = description.getLocking() == LockingType.OPTIMISTIC;
        this.returned = Payload.returned(description, entity);
        this.shown = this.returned.forPages().stream().map(field -> new Field(field, this.returned)).toList();
        Payload received = Payload.received(description, entity);
        this.added = received.forPages().stream().map(field -> new Field(field, received))
                .filter(field -> !field.isKey() || !entity.isPrimaryKeyGenerated()).toList();
    }

    /**
     * Return the name of the attribute with a record, in the model of a Thymeleaf page.
     */
    static String modelOf(String className) {
        String name = className.toLowerCase();
        return THYMELEAF_VARIABLES.contains(name) ? name + "Record" : name;
    }

    /**
     * Annotate a field that the forms of the Thymeleaf pages could not read back, or only without its time.
     */
    static void annotate(ProjectDescription description, DomainClassDescription entity, FieldDescription field, AnnotationContainer annotations) {
        if (entity.isGenerateFrontendController() && description.getFrontend() == Frontend.THYMELEAF && TIMES_WITH_ZONE.contains(field.getClassType())) {
            String format = "org.springframework.format.annotation.DateTimeFormat";
            annotations.add(ClassName.of(format), annotation -> annotation.set("iso", CodeBlock.of("$T.DATE_TIME", ClassName.of(format + ".ISO"))));
        }
    }

    String getClassName() {
        return this.entity.getClassName();
    }

    String getFolder() {
        return getClassName().toLowerCase();
    }

    String getPath() {
        return plural(getClassName().toLowerCase());
    }

    String getModel() {
        return modelOf(getClassName());
    }

    String getModels() {
        return getPath();
    }

    /**
     * Return what people call it, like "order item".
     */
    String getItem() {
        return AssociationField.separate(getClassName(), " ");
    }

    String getItemTitle() {
        return StringUtils.capitalize(getItem());
    }

    String getItems() {
        return plural(getItem());
    }

    String getItemsTitle() {
        return StringUtils.capitalize(getItems());
    }

    String getKeyName() {
        return nameIn(this.returned, this.entity.getPrimaryKeyField().getFieldName());
    }

    private String nameIn(Payload payload, String field) {
        return this.inBrowser ? payload.jsonNameOf(field) : field;
    }

    /**
     * Return the JavaScript for the key of a record in an address.
     */
    String getKeyPath() {
        String key = "record." + getKeyName();
        return this.shown.stream().anyMatch(field -> field.isKey() && field.isNumber()) ? key : "encodeURIComponent(" + key + ")";
    }

    boolean isVersioned() {
        return this.versioned;
    }

    List<Field> getShown() {
        return this.shown;
    }

    List<Field> getAdded() {
        return this.added;
    }

    List<Field> getEdited() {
        return this.added.stream().filter(Field::isEdited).toList();
    }

    boolean isYesNo() {
        return this.shown.stream().anyMatch(Field::isCheckbox);
    }

    boolean isLists() {
        return this.added.stream().anyMatch(Field::isList);
    }

    /**
     * Return the JavaScript for the boxes that nobody has clicked on yet, or {@code null} if there are none.
     */
    String getUnchecked() {
        String unchecked = this.added.stream().filter(Field::isCheckbox).map(field -> field.getName() + ": false").collect(Collectors.joining(", "));
        return unchecked.isEmpty() ? null : unchecked;
    }

    /**
     * Something about a record that a page shows or asks for.
     */
    class Field {

        private final String label;
        private final String name;
        private final String returnedName;
        private final String type;
        private final boolean key;
        private final boolean edited;

        private Field(Parameter field, Payload payload) {
            this.label = StringUtils.capitalize(AssociationField.separate(field.getName(), " ")).replaceAll("(?i)(^| )id(s?)$", "$1ID$2");
            this.name = nameIn(payload, field.getName());
            this.returnedName = nameIn(EntityPages.this.returned, field.getName());
            this.type = StringUtils.unqualify(field.getType());
            this.key = field.getName().equals(EntityPages.this.entity.getPrimaryKeyField().getFieldName());
            // One that is received but not returned, like a password, would seem empty in the form for a change
            this.edited = !this.key && EntityPages.this.returned.forPages().stream().anyMatch(other -> other.getName().equals(field.getName()));
        }

        String getName() {
            return this.name;
        }

        /**
         * Return the name for people, like "First name" or "Author ID".
         */
        String getLabel() {
            return this.label;
        }

        String getInput() {
            if (isNumber()) {
                return "number";
            }
            return switch (this.type) {
                case "Boolean" -> "checkbox";
                case "LocalDate" -> "date";
                case "LocalDateTime" -> "datetime-local";
                case "LocalTime" -> "time";
                default -> "text";
            };
        }

        /**
         * Return whether the browser would refuse what is between two whole numbers or minutes.
         */
        boolean isAnyStep() {
            return DECIMALS.contains(this.type) || this.type.equals("LocalDateTime") || this.type.equals("LocalTime");
        }

        boolean isTyped() {
            return !getInput().equals("text");
        }

        boolean isEdited() {
            return this.edited;
        }

        boolean isKey() {
            return this.key;
        }

        boolean isNumber() {
            return INTEGERS.contains(this.type) || DECIMALS.contains(this.type);
        }

        boolean isCheckbox() {
            return this.type.equals("Boolean") && !isKey();
        }

        boolean isList() {
            return this.type.equals("List");
        }

        /**
         * Return whether it is hard to read over several lines.
         */
        boolean isUnbroken() {
            return this.type.endsWith("Date") || this.type.endsWith("Time") || this.type.equals("Instant") || this.type.equals("UUID");
        }

        boolean isPlain() {
            return !isKey() && !isCheckbox();
        }

        /**
         * Return the value for people, in a Thymeleaf page.
         */
        String getPageText() {
            String value = getModel() + "." + this.name;
            return switch (this.type) {
                case "List" -> "#strings.listJoin(" + value + ", ', ')";
                case "Date" -> "#dates.format(" + value + ", 'yyyy-MM-dd HH:mm')";
                case "LocalDateTime" -> "#temporals.format(" + value + ", 'yyyy-MM-dd HH:mm')";
                case "LocalTime" -> "#temporals.format(" + value + ", 'HH:mm')";
                default -> value;
            };
        }

        /**
         * Return the value for people, in JavaScript.
         */
        String getScriptText() {
            return switch (this.type) {
                case "LocalDateTime" -> "record." + this.returnedName + "?.slice(0, 16).replace('T', ' ')";
                case "LocalTime" -> "record." + this.returnedName + "?.slice(0, 5)";
                default -> getScriptInput();
            };
        }

        /**
         * Return the value for an input, in JavaScript. The browser has no more than thousandths of a second.
         */
        String getScriptInput() {
            String value = "record." + this.returnedName;
            return switch (this.type) {
                case "List" -> value + "?.join(', ')";
                case "LocalDateTime" -> value + "?.slice(0, 19)";
                case "LocalTime" -> value + "?.slice(0, 8)";
                default -> value;
            };
        }

    }

}
