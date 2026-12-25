/*
 * Copyright 2012-2022 the original author or authors.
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

import java.nio.file.Path;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.lang.model.SourceVersion;

import io.spring.initializr.generator.buildsystem.BuildSystem;
import io.spring.initializr.generator.language.Language;
import io.spring.initializr.generator.packaging.Packaging;
import io.spring.initializr.generator.project.CloudProvider;
import io.spring.initializr.generator.project.Database;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.FieldDescription;
import io.spring.initializr.generator.project.GraphQlType;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.PackageStructure;
import io.spring.initializr.generator.project.MutableProjectDescription;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.version.Version;
import io.spring.initializr.metadata.DefaultMetadataElement;
import io.spring.initializr.metadata.Dependency;
import io.spring.initializr.metadata.InitializrConfiguration.Platform;
import io.spring.initializr.metadata.InitializrMetadata;
import io.spring.initializr.metadata.Type;
import io.spring.initializr.metadata.support.MetadataBuildItemMapper;

import org.springframework.util.Assert;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

/**
 * A default {@link ProjectRequestToDescriptionConverter} implementation that uses the
 * {@link InitializrMetadata metadata} to set default values for missing attributes if
 * necessary. Transparently transform the platform version if necessary using a
 * {@link ProjectRequestPlatformVersionTransformer}.
 *
 * @author Madhura Bhave
 * @author HaiTao Zhang
 * @author Stephane Nicoll
 * @author Nirbhay Mishra
 */
public class DefaultProjectRequestToDescriptionConverter
		implements ProjectRequestToDescriptionConverter<ProjectRequest> {

	private final ProjectRequestPlatformVersionTransformer platformVersionTransformer;

	public DefaultProjectRequestToDescriptionConverter() {
		this((version, metadata) -> version);
	}

	public DefaultProjectRequestToDescriptionConverter(
			ProjectRequestPlatformVersionTransformer platformVersionTransformer) {
		Assert.notNull(platformVersionTransformer, "PlatformVersionTransformer must not be null");
		this.platformVersionTransformer = platformVersionTransformer;
	}

	@Override
	public ProjectDescription convert(ProjectRequest request, InitializrMetadata metadata) {
		MutableProjectDescription description = new MutableProjectDescription();
		convert(request, description, metadata);
		return description;
	}

	/**
	 * Validate the specified {@link ProjectRequest request} and initialize the specified
	 * {@link ProjectDescription description}. Override any attribute of the description
	 * that are managed by this instance.
	 * @param request the request to validate
	 * @param description the description to initialize
	 * @param metadata the metadata instance to use to apply defaults if necessary
	 */
	public void convert(ProjectRequest request, MutableProjectDescription description, InitializrMetadata metadata) {
		validate(request, metadata);
		Version platformVersion = getPlatformVersion(request, metadata);
		List<Dependency> resolvedDependencies = getResolvedDependencies(request, platformVersion, metadata);
		validateDependencyRange(platformVersion, resolvedDependencies);

		description.setApplicationName(request.getApplicationName());
		description.setArtifactId(cleanInputValue(request.getArtifactId()));
		description.setBaseDirectory(request.getBaseDir());
		description.setBuildSystem(getBuildSystem(request, metadata));
		description.setDescription(request.getDescription());
		description.setGroupId(cleanInputValue(request.getGroupId()));
		description.setLanguage(Language.forId(request.getLanguage(), request.getJavaVersion()));
		description.setName(cleanInputValue(request.getName()));
		description.setPackageName(cleanInputValue(request.getPackageName()));
		description.setPackaging(Packaging.forId(request.getPackaging()));
		description.setPlatformVersion(platformVersion);
		description.setVersion(request.getVersion());
		description.setDomainClassDescriptions(request.getDomainClassDescriptions());
		description.setAssociationDescriptions(request.getAssociationDescriptions());
		description.setTransactional(request.isTransactional());
		description.setLocking(request.getLocking());
		description.setCloud(request.getCloud());
		description.setDatabaseVersion(request.getDatabaseVersion());
		description.setPackageStructure(request.getPackageStructure());
		description.setArchitecture(request.getArchitecture());
		resolvedDependencies.forEach((dependency) -> description.addDependency(dependency.getId(),
				MetadataBuildItemMapper.toDependency(dependency)));
	}

	/**
	 * Clean input value to rely on US-ascii character as much as possible.
	 * @param value the input value to clean
	 * @return a value that can be used as part of an identifier
	 */
	protected String cleanInputValue(String value) {
		return StringUtils.hasText(value) ? Normalizer.normalize(value, Normalizer.Form.NFKD).replaceAll("\\p{M}", "")
				: value;
	}

	private void validate(ProjectRequest request, InitializrMetadata metadata) {
		validatePlatformVersion(request, metadata);
		validateType(request.getType(), metadata);
		validateLanguage(request.getLanguage(), metadata);
		validatePackaging(request.getPackaging(), metadata);
		validateDependencies(request, metadata);
		validateCloud(request);
		validateDatabaseVersion(request);
		validateBaseDir(request.getBaseDir());
		if (StringUtils.hasText(request.getApplicationName())) {
			validateJavaName("application", request.getApplicationName());
		}
		validateDomainClasses(request);
		validateGraphQl(request.getDomainClassDescriptions()
			.stream()
			.filter(DomainClassDescription::isGenerateGraphQlController)
			.toList());
	}

	// The project is written to this directory before it is archived.
	private void validateBaseDir(String baseDir) {
		Path root = Path.of("project").toAbsolutePath();
		if (baseDir != null && !root.resolve(baseDir).normalize().startsWith(root)) {
			throw new InvalidProjectRequestException("Invalid base directory '" + baseDir + "'");
		}
	}

	private void validatePlatformVersion(ProjectRequest request, InitializrMetadata metadata) {
		Version platformVersion = Version.safeParse(request.getBootVersion());
		Platform platform = metadata.getConfiguration().getEnv().getPlatform();
		if (platformVersion != null && !platform.isCompatibleVersion(platformVersion)) {
			throw new InvalidProjectRequestException("Invalid Spring Boot version '" + platformVersion
					+ "', Spring Boot compatibility range is " + platform.determineCompatibilityRangeRequirement());
		}
	}

	private void validateType(String type, InitializrMetadata metadata) {
		if (type != null) {
			Type typeFromMetadata = metadata.getTypes().get(type);
			if (typeFromMetadata == null) {
				throw new InvalidProjectRequestException("Unknown type '" + type + "' check project metadata");
			}
			if (!typeFromMetadata.getTags().containsKey("build")) {
				throw new InvalidProjectRequestException(
						"Invalid type '" + type + "' (missing build tag) check project metadata");
			}
		}
	}

	private void validateLanguage(String language, InitializrMetadata metadata) {
		if (language != null) {
			DefaultMetadataElement languageFromMetadata = metadata.getLanguages().get(language);
			if (languageFromMetadata == null) {
				throw new InvalidProjectRequestException("Unknown language '" + language + "' check project metadata");
			}
		}
	}

	private void validatePackaging(String packaging, InitializrMetadata metadata) {
		if (packaging != null) {
			DefaultMetadataElement packagingFromMetadata = metadata.getPackagings().get(packaging);
			if (packagingFromMetadata == null) {
				throw new InvalidProjectRequestException(
						"Unknown packaging '" + packaging + "' check project metadata");
			}
		}
	}

	private void validateDependencies(ProjectRequest request, InitializrMetadata metadata) {
		List<String> dependencies = request.getDependencies();
		dependencies.forEach((dep) -> {
			Dependency dependency = metadata.getDependencies().get(dep);
			if (dependency == null) {
				throw new InvalidProjectRequestException("Unknown dependency '" + dep + "' check project metadata");
			}
		});
	}

	private void validateCloud(ProjectRequest request) {
		CloudProvider cloud = request.getCloud();
		if (cloud != CloudProvider.NONE && Collections.disjoint(cloud.getDatabases(), request.getDependencies())) {
			throw new InvalidProjectRequestException("The Terraform files for " + cloud
					+ " need one of these databases: " + String.join(", ", cloud.getDatabases()));
		}
	}

	private void validateDatabaseVersion(ProjectRequest request) {
		String version = request.getDatabaseVersion();
		if (version == null) {
			return;
		}
		Database database = Database.find(request.getDependencies());
		if (database == null) {
			throw new InvalidProjectRequestException("Database version '" + version
					+ "' needs one of these databases: "
					+ Stream.of(Database.values()).map(Database::getId).collect(Collectors.joining(", ")));
		}
		if (!database.getVersions().contains(version)) {
			throw new InvalidProjectRequestException("Unknown version '" + version + "' of " + database.getId()
					+ ", choose one of these: " + String.join(", ", database.getVersions()));
		}
	}

	private void validateDomainClasses(ProjectRequest request) {
		Set<String> classNames = new HashSet<>();
		request.getDomainClassDescriptions().forEach((domainClass) -> {
			String className = domainClass.getClassName();
			validateJavaName("entity", className);
			if (request.getPackageStructure() == PackageStructure.BY_ENTITY
					&& SourceVersion.isKeyword(className.toLowerCase(Locale.ROOT))) {
				throw new InvalidProjectRequestException("Entity '" + className
						+ "' can't have its own package, because Java uses the word '" + className.toLowerCase(Locale.ROOT)
						+ "' itself");
			}
			if (!classNames.add(className)) {
				throw new InvalidProjectRequestException("There is more than one entity '" + className + "'");
			}
			if (CollectionUtils.isEmpty(domainClass.getFields())) {
				throw new InvalidProjectRequestException("Entity '" + className + "' has no fields");
			}
			domainClass.getFields().forEach((field) -> {
				validateJavaName("field", field.getFieldName());
				if (!StringUtils.hasText(field.getClassType())) {
					throw new InvalidProjectRequestException(
							"Field '" + field.getFieldName() + "' of entity '" + className + "' has no type");
				}
				if (request.getLocking() == LockingType.OPTIMISTIC && "version".equalsIgnoreCase(field.getFieldName())) {
					throw new InvalidProjectRequestException("Entity '" + className
							+ "' can't have a field 'version', because optimistic locking adds one");
				}
			});
			validatePrimaryKey(domainClass);
		});
		request.getAssociationDescriptions().forEach((association) -> {
			for (String className : Arrays.asList(association.getFirstClassName(), association.getSecondClassName())) {
				if (!classNames.contains(className)) {
					throw new InvalidProjectRequestException("Unknown entity '" + className + "' in a relationship");
				}
			}
			if (association.getAssociationType() == null) {
				throw new InvalidProjectRequestException("The relationship between '" + association.getFirstClassName()
						+ "' and '" + association.getSecondClassName() + "' has no type");
			}
		});
	}

	// The application does not start with a schema that GraphQL can't read
	private void validateGraphQl(List<DomainClassDescription> domainClasses) {
		Set<String> types = new HashSet<>(GraphQlType.SCALARS);
		types.addAll(Set.of("Query", "Mutation", "Subscription", "String", "Int", "Float", "Boolean", "ID"));
		domainClasses.forEach((domainClass) -> {
			String className = domainClass.getClassName();
			domainClass.getFields().forEach((field) -> {
				if (GraphQlType.of(field.getClassType()) == null) {
					throw new InvalidProjectRequestException("Field '" + field.getFieldName() + "' of entity '" + className
							+ "' has a type that GraphQL can't use: " + field.getClassType());
				}
			});
			Stream.concat(Stream.of(className), domainClass.getFields().stream().map(FieldDescription::getFieldName))
				.filter((name) -> !GraphQlType.isName(name))
				.findFirst()
				.ifPresent((name) -> {
					throw new InvalidProjectRequestException("GraphQL can't use the name '" + name
							+ "', only letters from a to z, numbers and underscores, and not two underscores at the start");
				});
			for (String type : List.of(className, className + "Input", className + "Key")) {
				if (!types.add(type)) {
					throw new InvalidProjectRequestException("The GraphQL schema would have two types '" + type + "'");
				}
			}
		});
	}

	private void validatePrimaryKey(DomainClassDescription domainClass) {
		List<FieldDescription> fields = domainClass.getFields();
		long marked = fields.stream().filter(FieldDescription::isPrimaryKey).count();
		if (marked > 1) {
			throw new InvalidProjectRequestException(
					"Entity '" + domainClass.getClassName() + "' has more than one primary key");
		}
		if (marked == 0 && fields.stream().noneMatch((field) -> "id".equals(field.getFieldName()))) {
			throw new InvalidProjectRequestException("Entity '" + domainClass.getClassName()
					+ "' has no primary key, mark a field with 'primaryKey' or call it 'id'");
		}
	}

	// The names also become file names.
	private void validateJavaName(String kind, String name) {
		if (!StringUtils.hasText(name)) {
			throw new InvalidProjectRequestException("Every " + kind + " needs a name");
		}
		if (!SourceVersion.isIdentifier(name) || SourceVersion.isKeyword(name)) {
			throw new InvalidProjectRequestException("Invalid " + kind + " name '" + name + "'");
		}
	}

	private void validateDependencyRange(Version platformVersion, List<Dependency> resolvedDependencies) {
		resolvedDependencies.forEach((dep) -> {
			if (!dep.match(platformVersion)) {
				throw new InvalidProjectRequestException(
						"Dependency '" + dep.getId() + "' is not compatible " + "with Spring Boot " + platformVersion);
			}
		});
	}

	private BuildSystem getBuildSystem(ProjectRequest request, InitializrMetadata metadata) {
		Map<String, String> typeTags = metadata.getTypes().get(request.getType()).getTags();
		String id = typeTags.get("build");
		String dialect = typeTags.get("dialect");
		return BuildSystem.forIdAndDialect(id, dialect);
	}

	private Version getPlatformVersion(ProjectRequest request, InitializrMetadata metadata) {
		String versionText = (request.getBootVersion() != null) ? request.getBootVersion()
				: metadata.getBootVersions().getDefault().getId();
		Version version = Version.parse(versionText);
		return this.platformVersionTransformer.transform(version, metadata);
	}

	private List<Dependency> getResolvedDependencies(ProjectRequest request, Version platformVersion,
			InitializrMetadata metadata) {
		List<String> depIds = request.getDependencies();
		return depIds.stream().map((it) -> {
			Dependency dependency = metadata.getDependencies().get(it);
			return dependency.resolve(platformVersion);
		}).collect(Collectors.toList());
	}

}
