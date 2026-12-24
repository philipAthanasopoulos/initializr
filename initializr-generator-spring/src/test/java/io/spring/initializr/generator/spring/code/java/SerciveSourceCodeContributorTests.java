package io.spring.initializr.generator.spring.code.java;

import io.spring.initializr.generator.buildsystem.maven.MavenBuildSystem;
import io.spring.initializr.generator.language.java.JavaLanguage;
import io.spring.initializr.generator.packaging.war.WarPackaging;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.MutableProjectDescription;
import io.spring.initializr.generator.spring.code.SourceCodeProjectGenerationConfiguration;
import io.spring.initializr.generator.test.project.ProjectAssetTester;
import io.spring.initializr.generator.test.project.ProjectStructure;
import io.spring.initializr.generator.version.Version;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class SerciveSourceCodeContributorTests {
    private ProjectAssetTester projectTester;

    @BeforeEach
    void setup(@TempDir Path directory) {
        FieldDescription idField = new FieldDescription("id", "java.lang.Long");
        FieldDescription firstName = new FieldDescription("firstName", "java.lang.String");
        DomainClassDescription domainClass = new DomainClassDescription();
        domainClass.setClassName("User");
        domainClass.setFields(List.of(idField, firstName));
        domainClass.setGenerateRestController(true);

        this.projectTester = new ProjectAssetTester().withIndentingWriterFactory()
                .withConfiguration(SourceCodeProjectGenerationConfiguration.class, JavaProjectGenerationConfiguration.class)
                .withDirectory(directory)
                .withDescriptionCustomizer((description) -> {
                    description.setDomainClassDescriptions(List.of(domainClass));
                    description.setLanguage(new JavaLanguage());
                    if (description.getPlatformVersion() == null) {
                        description.setPlatformVersion(Version.parse("2.1.0.RELEASE"));
                    }
                    description.setBuildSystem(new MavenBuildSystem());
                });
    }

    @Test
    void serviceClassFileIsContributed() {
        MutableProjectDescription description = new MutableProjectDescription();
        ProjectStructure project = this.projectTester.generate(description);
        assertThat(project).containsFiles("src/main/java/com/example/demo/services/UserService.java");
    }

    @Test
    void serviceCodeIsContributedCorrectly() {
        MutableProjectDescription description = new MutableProjectDescription();
        description.setPackaging(new WarPackaging());
        description.setApplicationName("MyDemoApplication");
        ProjectStructure project = this.projectTester.generate(description);
        assertThat(project).textFile("src/main/java/com/example/demo/services/UserService.java")
                .containsExactly(
                        "package com.example.demo.services;",
                        "",
                        "import com.example.demo.domain.User;",
                        "import com.example.demo.repositories.UserRepository;",
                        "import java.util.List;",
                        "import org.springframework.http.HttpStatus;",
                        "import org.springframework.stereotype.Service;",
                        "import org.springframework.web.server.ResponseStatusException;",
                        "",
                        "@Service",
                        "public class UserService {",
                        "",
                        "    private final UserRepository userRepository;",
                        "",
                        "    public UserService(UserRepository userRepository) {",
                        "        this.userRepository = userRepository;",
                        "    }",
                        "",
                        "    public List<User> getAllUsers() {",
                        "        return userRepository.findAll();",
                        "    }",
                        "",
                        "    public User getUserById(Long id) {",
                        "        return this.userRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));",
                        "    }",
                        "",
                        "    public User saveUser(User user) {",
                        "        user.setId(null);",
                        "        return this.userRepository.save(user);",
                        "    }",
                        "",
                        "    public User updateUser(User user, Long id) {",
                        "        User existingUser = getUserById(id);",
                        "        if (user.getFirstName() != null) {",
                        "        \texistingUser.setFirstName(user.getFirstName());",
                        "        }",
                        "        return this.userRepository.save(existingUser);",
                        "    }",
                        "",
                        "    public void deleteUserById(Long id) {",
                        "        this.userRepository.deleteById(id);",
                        "    }",
                        "}"
                );
    }
}
