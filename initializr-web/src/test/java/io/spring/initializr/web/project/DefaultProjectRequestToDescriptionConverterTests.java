/*
 * Copyright 2012-2023 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.spring.initializr.web.project;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.spring.initializr.generator.buildsystem.gradle.GradleBuildSystem;
import io.spring.initializr.generator.project.AssociationDescription;
import io.spring.initializr.generator.project.AssociationType;
import io.spring.initializr.generator.project.CloudProvider;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.PackageStructure;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.test.InitializrMetadataTestBuilder;
import io.spring.initializr.generator.version.Version;
import io.spring.initializr.generator.version.VersionRange;
import io.spring.initializr.metadata.Dependency;
import io.spring.initializr.metadata.InitializrMetadata;
import io.spring.initializr.metadata.Type;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link DefaultProjectRequestToDescriptionConverter}.
 *
 * @author Madhura Bhave
 * @author Stephane Nicoll
 * @author HaiTao Zhang
 */
class DefaultProjectRequestToDescriptionConverterTests {

	private InitializrMetadata metadata = InitializrMetadataTestBuilder.withDefaults().build();

	private final DefaultProjectRequestToDescriptionConverter converter = new DefaultProjectRequestToDescriptionConverter();

	@Test
	void convertWhenArtifactIdHasAccentCleanValue() {
		ProjectRequest request = createProjectRequest();
		request.setArtifactId("tëst-âpp");
		ProjectDescription description = this.converter.convert(request, this.metadata);
		assertThat(description.getArtifactId()).isEqualTo("test-app");
	}

	@Test
	void convertWhenGroupIdHasAccentCleanValue() {
		ProjectRequest request = createProjectRequest();
		request.setGroupId("com.êxample.äpp");
		ProjectDescription description = this.converter.convert(request, this.metadata);
		assertThat(description.getGroupId()).isEqualTo("com.example.app");
	}

	@Test
	void convertWhenNameHasAccentCleanValue() {
		ProjectRequest request = createProjectRequest();
		request.setName("My Demö");
		ProjectDescription description = this.converter.convert(request, this.metadata);
		assertThat(description.getName()).isEqualTo("My Demo");
	}

	@Test
	void convertWhenPackageNameHasAccentCleanValue() {
		ProjectRequest request = createProjectRequest();
		request.setPackageName("com.êxample.äpp");
		ProjectDescription description = this.converter.convert(request, this.metadata);
		assertThat(description.getPackageName()).isEqualTo("com.example.app");
	}

	@Test
	void convertWhenTypeIsInvalidShouldThrowException() {
		ProjectRequest request = createProjectRequest();
		request.setType("foo-build");
		assertThatExceptionOfType(InvalidProjectRequestException.class)
			.isThrownBy(() -> this.converter.convert(request, this.metadata))
			.withMessage("Unknown type 'foo-build' check project metadata");
	}

	@Test
	void convertWhenTypeDoesNotDefineBuildTagShouldThrowException() {
		Type type = new Type();
		type.setId("example-project");
		InitializrMetadata testMetadata = InitializrMetadataTestBuilder.withDefaults().addType(type).build();
		ProjectRequest request = createProjectRequest();
		request.setType("example-project");
		assertThatExceptionOfType(InvalidProjectRequestException.class)
			.isThrownBy(() -> this.converter.convert(request, testMetadata))
			.withMessage("Invalid type 'example-project' (missing build tag) check project metadata");
	}

	@Test
	void convertWhenTypeDoesNotDefineDialectTagShouldUseDefaultDialect() {
		InitializrMetadata metadata = InitializrMetadataTestBuilder.withDefaults()
			.addType("foo", true, "/foo.zip", GradleBuildSystem.ID, null, "test")
			.build();
		ProjectRequest request = createProjectRequest();
		request.setType("foo");
		assertThat(this.converter.convert(request, metadata).getBuildSystem().dialect())
			.isEqualTo(GradleBuildSystem.DIALECT_GROOVY);
	}

	@Test
	void convertWhenTypeDefinesDialectTagShouldUseDialect() {
		InitializrMetadata metadata = InitializrMetadataTestBuilder.withDefaults()
			.addType("foo", true, "/foo.zip", GradleBuildSystem.ID, GradleBuildSystem.DIALECT_KOTLIN, "test")
			.build();
		ProjectRequest request = createProjectRequest();
		request.setType("foo");
		assertThat(this.converter.convert(request, metadata).getBuildSystem().dialect())
			.isEqualTo(GradleBuildSystem.DIALECT_KOTLIN);
	}

	@Test
	void convertWhenPlatformCompatibilityRangeIsNotSetShouldNotThrowException() {
		this.metadata = InitializrMetadataTestBuilder.withDefaults().setPlatformCompatibilityRange(null).build();
		ProjectRequest request = createProjectRequest();
		request.setBootVersion("1.5.9.RELEASE");
		assertThat(this.converter.convert(request, this.metadata).getPlatformVersion())
			.isEqualTo(Version.parse("1.5.9.RELEASE"));
	}

	@Test
	void convertShouldCallProjectRequestVersionTransformer() {
		ProjectRequestPlatformVersionTransformer transformer = mock(ProjectRequestPlatformVersionTransformer.class);
		Version v1Format = Version.parse("2.4.0.RELEASE");
		given(transformer.transform(v1Format, this.metadata)).willReturn(Version.parse("2.4.0"));
		ProjectRequest request = createProjectRequest();
		request.setBootVersion("2.4.0.RELEASE");
		ProjectDescription description = new DefaultProjectRequestToDescriptionConverter(transformer).convert(request,
				this.metadata);
		assertThat(description.getPlatformVersion()).hasToString("2.4.0");
		verify(transformer).transform(v1Format, this.metadata);
	}

	@Test
	void convertWhenSpringBootVersionInvalidShouldThrowException() {
		this.metadata = InitializrMetadataTestBuilder.withDefaults()
			.setPlatformCompatibilityRange("[2.0.0.RELEASE,2.3.0.M1)")
			.build();
		ProjectRequest request = createProjectRequest();
		request.setBootVersion("1.5.9.RELEASE");
		assertThatExceptionOfType(InvalidProjectRequestException.class)
			.isThrownBy(() -> this.converter.convert(request, this.metadata))
			.withMessage(
					"Invalid Spring Boot version '1.5.9.RELEASE', Spring Boot compatibility range is >=2.0.0.RELEASE and <2.3.0.M1");
	}

	@Test
	void convertWhenPackagingIsInvalidShouldThrowException() {
		ProjectRequest request = createProjectRequest();
		request.setPackaging("star");
		assertThatExceptionOfType(InvalidProjectRequestException.class)
			.isThrownBy(() -> this.converter.convert(request, this.metadata))
			.withMessage("Unknown packaging 'star' check project metadata");
	}

	@Test
	void convertWhenLanguageIsInvalidShouldThrowException() {
		ProjectRequest request = createProjectRequest();
		request.setLanguage("english");
		assertThatExceptionOfType(InvalidProjectRequestException.class)
			.isThrownBy(() -> this.converter.convert(request, this.metadata))
			.withMessage("Unknown language 'english' check project metadata");
	}

	@Test
	void convertWhenDependencyNotPresentShouldThrowException() {
		ProjectRequest request = createProjectRequest();
		request.setDependencies(Collections.singletonList("invalid"));
		assertThatExceptionOfType(InvalidProjectRequestException.class)
			.isThrownBy(() -> this.converter.convert(request, this.metadata))
			.withMessage("Unknown dependency 'invalid' check project metadata");
	}

	@Test
	void convertWhenDependencyOutOfRangeShouldThrowException() {
		Dependency dependency = Dependency.withId("foo");
		dependency.setRange(new VersionRange(Version.parse("2.5.0.M1")));
		InitializrMetadata metadata = InitializrMetadataTestBuilder.withDefaults()
			.addDependencyGroup("foo", dependency)
			.build();
		ProjectRequest request = createProjectRequest();
		request.setDependencies(Collections.singletonList("foo"));
		assertThatExceptionOfType(InvalidProjectRequestException.class)
			.isThrownBy(() -> this.converter.convert(request, metadata))
			.withMessage("Dependency 'foo' is not compatible " + "with Spring Boot 2.4.1");
	}

	@Test
	void convertShouldSetApplicationNameForProjectDescriptionFromRequestWhenPresent() {
		ProjectRequest request = createProjectRequest();
		request.setApplicationName("MyApplication");
		ProjectDescription description = this.converter.convert(request, this.metadata);
		assertThat(description.getApplicationName()).isEqualTo("MyApplication");
	}

	@Test
	void convertShouldSetGroupIdAndArtifactIdFromRequest() {
		ProjectRequest request = createProjectRequest();
		request.setArtifactId("foo");
		request.setGroupId("com.example");
		ProjectDescription description = this.converter.convert(request, this.metadata);
		assertThat(description.getGroupId()).isEqualTo("com.example");
		assertThat(description.getArtifactId()).isEqualTo("foo");
	}

	@Test
	void convertShouldSetVersionFromRequest() {
		ProjectRequest request = createProjectRequest();
		request.setVersion("1.0.2-SNAPSHOT");
		ProjectDescription description = this.converter.convert(request, this.metadata);
		assertThat(description.getVersion()).isEqualTo("1.0.2-SNAPSHOT");
	}

	@Test
	void convertShouldSetBaseDirectoryFromRequest() {
		ProjectRequest request = createProjectRequest();
		request.setBaseDir("my-path");
		ProjectDescription description = this.converter.convert(request, this.metadata);
		assertThat(description.getBaseDirectory()).isEqualTo("my-path");
	}

	@Test
	void convertShouldSetBuildSystemFromRequestTypeAndBuildTag() {
		Type type = new Type();
		type.setId("example-type");
		type.getTags().put("build", "gradle");
		InitializrMetadata testMetadata = InitializrMetadataTestBuilder.withDefaults().addType(type).build();
		ProjectRequest request = createProjectRequest();
		request.setType("example-type");
		ProjectDescription description = this.converter.convert(request, testMetadata);
		assertThat(description.getBuildSystem()).isInstanceOf(GradleBuildSystem.class);
	}

	@Test
	void convertShouldSetDescriptionFromRequest() {
		ProjectRequest request = createProjectRequest();
		request.setDescription("This is my demo project");
		ProjectDescription description = this.converter.convert(request, this.metadata);
		assertThat(description.getDescription()).isEqualTo("This is my demo project");
	}

	@Test
	void convertShouldSetPackagingFromRequest() {
		ProjectRequest request = createProjectRequest();
		request.setPackaging("war");
		ProjectDescription description = this.converter.convert(request, this.metadata);
		assertThat(description.getPackaging().id()).isEqualTo("war");
	}

	@Test
	void convertShouldSetPlatformVersionFromRequest() {
		ProjectRequest request = createProjectRequest();
		request.setBootVersion("2.0.3");
		ProjectDescription description = this.converter.convert(request, this.metadata);
		assertThat(description.getPlatformVersion()).isEqualTo(Version.parse("2.0.3"));
	}

	@Test
	void convertShouldSetLanguageForProjectDescriptionFromRequest() {
		ProjectRequest request = createProjectRequest();
		request.setJavaVersion("1.8");
		ProjectDescription description = this.converter.convert(request, this.metadata);
		assertThat(description.getLanguage().id()).isEqualTo("java");
		assertThat(description.getLanguage().jvmVersion()).isEqualTo("1.8");
	}

	@Test
	void convertWhenEntityIsInvalidShouldThrowException() {
		assertInvalid("Every entity needs a name", entity("", "id"));
		assertInvalid("Invalid entity name '../../Book'", entity("../../Book", "id"));
		assertInvalid("Invalid entity name 'class'", entity("class", "id"));
		assertInvalid("There is more than one entity 'Book'", entity("Book", "id"), entity("Book", "id"));
		assertInvalid("Entity 'Book' has no fields", entity("Book"));
		assertInvalid("Every field needs a name", entity("Book", "id", null));
		assertInvalid("Invalid field name 'first name'", entity("Book", "id", "first name"));
		DomainClassDescription untyped = entity("Book", "id");
		untyped.getFields().get(0).setClassType(null);
		assertInvalid("Field 'id' of entity 'Book' has no type", untyped);
	}

	@Test
	void convertWhenGraphQlCanNotHaveAnEntityShouldThrowException() {
		assertInvalid("The GraphQL schema would have two types 'Query'", graphQl(entity("Query", "id")));
		assertInvalid("The GraphQL schema would have two types 'BookInput'", graphQl(entity("Book", "id")),
				graphQl(entity("BookInput", "id")));
		assertInvalid("GraphQL can't use the name 'größe', only letters from a to z, numbers and underscores, "
				+ "and not two underscores at the start", graphQl(entity("Book", "id", "größe")));
		DomainClassDescription book = graphQl(entity("Book", "id", "tags"));
		book.getFields().get(1).setClassType("java.util.Map");
		assertInvalid("Field 'tags' of entity 'Book' has a type that GraphQL can't use: java.util.Map", book);

		ProjectRequest request = createProjectRequest();
		request.setDomainClassDescriptions(List.of(entity("Query", "id", "größe")));
		assertThat(this.converter.convert(request, this.metadata).getDomainClassDescriptions()).hasSize(1);
	}

	private DomainClassDescription graphQl(DomainClassDescription entity) {
		entity.setGenerateGraphQlController(true);
		return entity;
	}

	@Test
	void convertWhenCloudHasNoSuitableDatabaseShouldThrowException() {
		InitializrMetadata metadata = InitializrMetadataTestBuilder.withDefaults()
			.addDependencyGroup("sql", "postgresql", "sqlite")
			.build();
		ProjectRequest request = createProjectRequest();
		request.setCloud(CloudProvider.AWS);
		request.setDependencies(List.of("sqlite"));
		assertThatExceptionOfType(InvalidProjectRequestException.class)
			.isThrownBy(() -> this.converter.convert(request, metadata))
			.withMessage("The Terraform files for AWS need one of these databases: postgresql, mysql, mariadb");
		request.setDependencies(List.of("postgresql"));
		assertThat(this.converter.convert(request, metadata).getCloud()).isEqualTo(CloudProvider.AWS);
	}

	@Test
	void convertWhenDatabaseHasNoSuchVersionShouldThrowException() {
		InitializrMetadata metadata = InitializrMetadataTestBuilder.withDefaults()
			.addDependencyGroup("sql", "postgresql", "sqlite")
			.build();
		ProjectRequest request = createProjectRequest();
		request.setDatabaseVersion("8.4");
		request.setDependencies(List.of("postgresql"));
		assertThatExceptionOfType(InvalidProjectRequestException.class)
			.isThrownBy(() -> this.converter.convert(request, metadata))
			.withMessage("Unknown version '8.4' of postgresql, choose one of these: 18, 17, 16, 15");
		request.setDependencies(List.of("sqlite"));
		assertThatExceptionOfType(InvalidProjectRequestException.class)
			.isThrownBy(() -> this.converter.convert(request, metadata))
			.withMessage("Database version '8.4' needs one of these databases: "
					+ "postgresql, mysql, mariadb, oracle, sqlserver");
		request.setDependencies(List.of("postgresql"));
		request.setDatabaseVersion("17");
		assertThat(this.converter.convert(request, metadata).getDatabaseVersion()).isEqualTo("17");
	}

	@Test
	void convertWhenEntityCanNotHaveItsOwnPackageShouldThrowException() {
		ProjectRequest request = createProjectRequest();
		request.setDomainClassDescriptions(List.of(entity("Package", "id")));
		assertThat(this.converter.convert(request, this.metadata).getPackageStructure())
			.isEqualTo(PackageStructure.BY_LAYER);
		request.setPackageStructure(PackageStructure.BY_ENTITY);
		assertThatExceptionOfType(InvalidProjectRequestException.class)
			.isThrownBy(() -> this.converter.convert(request, this.metadata))
			.withMessage("Entity 'Package' can't have its own package, because Java uses the word 'package' itself");
		request.setDomainClassDescriptions(List.of(entity("User", "id")));
		assertThat(this.converter.convert(request, this.metadata).getPackageStructure())
			.isEqualTo(PackageStructure.BY_ENTITY);
	}

	@Test
	void convertWhenPrimaryKeyIsInvalidShouldThrowException() {
		DomainClassDescription book = entity("Book", "isbn", "title");
		assertInvalid("Entity 'Book' has no primary key, mark a field with 'primaryKey' or call it 'id'", book);
		book.getFields().forEach((field) -> field.setPrimaryKey(true));
		assertInvalid("Entity 'Book' has more than one primary key", book);
		book.getFields().get(1).setPrimaryKey(false);
		ProjectRequest request = createProjectRequest();
		request.setDomainClassDescriptions(List.of(book));
		assertThat(this.converter.convert(request, this.metadata).getDomainClassDescriptions().get(0).getPrimaryKeyField())
			.isSameAs(book.getFields().get(0));
	}

	@Test
	void convertShouldSetTransactionsAndLockingFromRequest() {
		ProjectRequest request = createProjectRequest();
		request.setDomainClassDescriptions(List.of(entity("Book", "id", "version")));
		ProjectDescription description = this.converter.convert(request, this.metadata);
		assertThat(description.isTransactional()).isFalse();
		assertThat(description.getLocking()).isEqualTo(LockingType.NONE);
		request.setLocking(LockingType.PESSIMISTIC);
		description = this.converter.convert(request, this.metadata);
		assertThat(description.isTransactional()).isTrue();
		assertThat(description.getLocking()).isEqualTo(LockingType.PESSIMISTIC);
		request.setLocking(LockingType.OPTIMISTIC);
		assertInvalid("Entity 'Book' can't have a field 'version', because optimistic locking adds one", request);
	}

	@Test
	void convertWhenAssociationIsInvalidShouldThrowException() {
		ProjectRequest request = createProjectRequest();
		request.setDomainClassDescriptions(List.of(entity("Author", "id"), entity("Book", "id")));
		request.setAssociationDescriptions(
				List.of(new AssociationDescription("Author", "Gone", AssociationType.ONE_TO_MANY)));
		assertInvalid("Unknown entity 'Gone' in a relationship", request);
		request.setAssociationDescriptions(List.of(new AssociationDescription("Author", "Book", null)));
		assertInvalid("The relationship between 'Author' and 'Book' has no type", request);
	}

	@Test
	void convertWhenPathLeavesTheProjectShouldThrowException() {
		for (String baseDir : List.of("../other", "a/../../other", "/other")) {
			ProjectRequest request = createProjectRequest();
			request.setBaseDir(baseDir);
			assertInvalid("Invalid base directory '" + baseDir + "'", request);
		}
		ProjectRequest nested = createProjectRequest();
		nested.setBaseDir("parent/demo");
		assertThat(this.converter.convert(nested, this.metadata).getBaseDirectory()).isEqualTo("parent/demo");
		ProjectRequest request = createProjectRequest();
		request.setApplicationName("../DemoApplication");
		assertInvalid("Invalid application name '../DemoApplication'", request);
	}

	private void assertInvalid(String message, DomainClassDescription... entities) {
		ProjectRequest request = createProjectRequest();
		request.setDomainClassDescriptions(List.of(entities));
		assertInvalid(message, request);
	}

	private void assertInvalid(String message, ProjectRequest request) {
		assertThatExceptionOfType(InvalidProjectRequestException.class)
			.isThrownBy(() -> this.converter.convert(request, this.metadata))
			.withMessage(message);
	}

	private DomainClassDescription entity(String className, String... fieldNames) {
		List<FieldDescription> fields = Arrays.stream(fieldNames)
			.map((name) -> new FieldDescription(name, "java.lang.Long"))
			.toList();
		return new DomainClassDescription(className, fields, false, false, false);
	}

	private ProjectRequest createProjectRequest() {
		WebProjectRequest request = new WebProjectRequest();
		request.initialize(this.metadata);
		return request;
	}

}
