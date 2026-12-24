package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.buildsystem.Dependency;
import io.spring.initializr.generator.buildsystem.maven.MavenBuildSystem;
import io.spring.initializr.generator.language.java.JavaLanguage;
import io.spring.initializr.generator.project.Architecture;
import io.spring.initializr.generator.project.AssociationDescription;
import io.spring.initializr.generator.project.AssociationType;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.McpOperation;
import io.spring.initializr.generator.project.MutableProjectDescription;
import io.spring.initializr.generator.project.PackageStructure;
import io.spring.initializr.generator.spring.build.BuildProjectGenerationConfiguration;
import io.spring.initializr.generator.spring.build.maven.MavenProjectGenerationConfiguration;
import io.spring.initializr.generator.spring.code.SourceCodeProjectGenerationConfiguration;
import io.spring.initializr.generator.test.InitializrMetadataTestBuilder;
import io.spring.initializr.generator.test.project.ProjectAssetTester;
import io.spring.initializr.generator.test.project.ProjectStructure;
import io.spring.initializr.generator.version.Version;
import io.spring.initializr.metadata.InitializrMetadata;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for the {@link PackageStructure} and the {@link Architecture} of the classes that are written for the entities.
 */
class PackageStructureTests {

    private static final String ROOT = "src/main/java/com/example/demo/";

    @TempDir
    Path directory;

    @Test
    void byLayerIsTheDefault() {
        ProjectStructure project = generate(new MutableProjectDescription());
        assertThat(project).containsFiles(ROOT + "domain/OrderItem.java", ROOT + "repositories/OrderItemRepository.java",
                ROOT + "services/OrderItemService.java", ROOT + "controllers/api/OrderItemController.java",
                ROOT + "controllers/web/OrderItemWebController.java", ROOT + "controllers/graphql/OrderItemGraphQlController.java",
                ROOT + "controllers/graphql/GraphQlErrors.java", ROOT + "mcpServices/OrderItemMcpService.java");
        assertThat(project).textFile(ROOT + "domain/Customer.java").contains("private List<OrderItem> orderItems;")
                .doesNotContain("import com.example");
    }

    @Test
    void byEntityHasTheClassesOfAnEntityTogether() {
        MutableProjectDescription description = new MutableProjectDescription();
        description.setPackageStructure(PackageStructure.BY_ENTITY);
        ProjectStructure project = generate(description);
        assertThat(project).containsFiles(ROOT + "orderitem/OrderItem.java", ROOT + "orderitem/OrderItemRepository.java",
                ROOT + "orderitem/OrderItemService.java", ROOT + "orderitem/OrderItemController.java",
                ROOT + "orderitem/OrderItemWebController.java", ROOT + "orderitem/OrderItemGraphQlController.java",
                ROOT + "orderitem/OrderItemMcpService.java", ROOT + "customer/Customer.java", ROOT + "config/GraphQlErrors.java");
        assertThat(project).doesNotContainDirectories(ROOT + "domain", ROOT + "repositories", ROOT + "services",
                ROOT + "controllers", ROOT + "mcpServices");
        assertThat(project).textFile(ROOT + "config/GraphQlErrors.java").startsWith("package com.example.demo.config;");
    }

    @Test
    void byEntityImportsTheOtherEntities() {
        MutableProjectDescription description = new MutableProjectDescription();
        description.setPackageStructure(PackageStructure.BY_ENTITY);
        ProjectStructure project = generate(description);
        // With Lombok it only has the field, and no methods with the type
        assertThat(project).textFile(ROOT + "customer/Customer.java").startsWith("package com.example.demo.customer;")
                .contains("import com.example.demo.orderitem.OrderItem;", "private List<OrderItem> orderItems;");
        assertThat(project).textFile(ROOT + "orderitem/OrderItem.java").contains("import com.example.demo.customer.Customer;");
        assertThat(project).textFile(ROOT + "orderitem/OrderItemService.java")
                .contains("import com.example.demo.customer.CustomerRepository;", "public List<OrderItem> getAllOrderItems()")
                .doesNotContain("import com.example.demo.orderitem");
    }

    @Test
    void mvcHasNoServices() {
        ProjectStructure project = generate(mvc());
        assertThat(project).doesNotContainDirectories(ROOT + "services");
        for (String controller : List.of("controllers/api/OrderItemController", "controllers/web/OrderItemWebController",
                "controllers/graphql/OrderItemGraphQlController", "mcpServices/OrderItemMcpService")) {
            // Only the owner of the association looks up the customer
            assertThat(project).textFile(ROOT + controller + ".java").doesNotContain("OrderItemService")
                    .contains("private final OrderItemRepository orderitemRepository;", "private final CustomerRepository customerRepository;",
                            "private void loadLinks(OrderItem orderitem)");
        }
        assertThat(project).textFile(ROOT + "controllers/api/CustomerController.java").contains("customerRepository.findAll()")
                .doesNotContain("OrderItemRepository", "loadLinks");
    }

    @Test
    void mvcHasTheRulesOfTheServiceInTheController() {
        MutableProjectDescription description = mvc();
        description.setTransactional(true);
        description.setLocking(LockingType.OPTIMISTIC);
        ProjectStructure project = generate(description);
        assertThat(project).textFile(ROOT + "controllers/web/CustomerWebController.java").containsSubsequence(
                "@GetMapping", "@Transactional(readOnly = true)", "public String list(Model model) {",
                "@PostMapping(\"/edit/{id}\")", "@Transactional", "public String submitEdit(",
                "orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));", "HttpStatus.CONFLICT",
                "this.customerRepository.saveAndFlush(existingCustomer);", "return \"redirect:/customers\";",
                "public String delete(", "Customer is still in use", "return \"redirect:/customers\";");
        assertThat(project).textFile(ROOT + "mcpServices/CustomerMcpService.java").containsSubsequence(
                "@Transactional", "Customer changedCustomer = toCustomer();", "changedCustomer.setVersion(version);",
                "Customer existingCustomer = this.customerRepository.findById(id)", "return this.customerRepository.saveAndFlush(existingCustomer);");
    }

    @Test
    void mvcToolsThatOnlyReadNeedNoOtherRepositories() {
        MutableProjectDescription description = mvc();
        DomainClassDescription orderItem = entity("OrderItem");
        orderItem.setMcpOperations(Set.of(McpOperation.GET_ALL));
        ProjectStructure project = generate(description, orderItem);
        assertThat(project).textFile(ROOT + "mcpServices/OrderItemMcpService.java").contains("return orderitemRepository.findAll();")
                .doesNotContain("CustomerRepository", "loadLinks");
    }

    private static MutableProjectDescription mvc() {
        MutableProjectDescription description = new MutableProjectDescription();
        description.setArchitecture(Architecture.MVC);
        return description;
    }

    private ProjectStructure generate(MutableProjectDescription description) {
        return generate(description, entity("OrderItem"));
    }

    private ProjectStructure generate(MutableProjectDescription description, DomainClassDescription orderItem) {
        description.setLanguage(new JavaLanguage());
        description.setBuildSystem(new MavenBuildSystem());
        description.setPlatformVersion(Version.parse("4.2.1"));
        description.setDomainClassDescriptions(List.of(entity("Customer"), orderItem));
        description.setAssociationDescriptions(List.of(new AssociationDescription("Customer", "OrderItem", AssociationType.ONE_TO_MANY)));
        description.addDependency("spring-ai-mcp-server", Dependency.withCoordinates("com.example", "mcp"));
        return new ProjectAssetTester().withIndentingWriterFactory()
                .withBean(InitializrMetadata.class, () -> InitializrMetadataTestBuilder.withDefaults().build())
                .withConfiguration(SourceCodeProjectGenerationConfiguration.class, JavaProjectGenerationConfiguration.class,
                        BuildProjectGenerationConfiguration.class, MavenProjectGenerationConfiguration.class, GraphQlProjectGenerationConfiguration.class)
                .withDirectory(this.directory)
                .generate(description);
    }

    private static DomainClassDescription entity(String name) {
        DomainClassDescription entity = new DomainClassDescription(name, List.of(new FieldDescription("id", "java.lang.Long")), true, true, true);
        entity.setGenerateGraphQlController(true);
        return entity;
    }

}
