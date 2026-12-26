/*
 * Copyright 2012-2024 the original author or authors.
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

package io.spring.initializr.generator.spring.properties;

import java.nio.file.Path;

import io.spring.initializr.generator.buildsystem.Dependency;
import io.spring.initializr.generator.buildsystem.maven.MavenBuildSystem;
import io.spring.initializr.generator.language.java.JavaLanguage;
import io.spring.initializr.generator.project.MutableProjectDescription;
import io.spring.initializr.generator.spring.code.SourceCodeProjectGenerationConfiguration;
import io.spring.initializr.generator.spring.code.java.JavaProjectGenerationConfiguration;
import io.spring.initializr.generator.test.project.ProjectAssetTester;
import io.spring.initializr.generator.version.Version;
import org.assertj.core.api.ListAssert;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link ApplicationPropertiesProjectGenerationConfiguration}.
 */
class ApplicationPropertiesProjectGenerationConfigurationTests {

	private static final String POOL_SIZE = "spring.datasource.hikari.maximum-pool-size=1";

	private final MutableProjectDescription description = new MutableProjectDescription();

	private String platformVersion = "4.0.0";

	@TempDir
	Path directory;

	@Test
	void mcpServerHasTheNameOfTheProject() {
		this.description.setArtifactId("library");
		assertProperties("spring-ai-mcp-server").contains("spring.ai.mcp.server.name=library",
				"spring.ai.mcp.server.protocol=streamable");
	}

	@Test
	void sqliteHasOneConnectionWithTransactions() {
		assertProperties("sqlite").doesNotContain(POOL_SIZE);
		this.description.setTransactional(true);
		assertProperties("sqlite").contains(POOL_SIZE);
	}

	@Test
	void cacheHasItsSettingsTogether() {
		assertProperties("cache-caffeine").noneMatch((line) -> line.contains("cache"));
		assertProperties("data-jpa").containsSequence(
				"spring.jpa.properties.hibernate.cache.use_second_level_cache=true",
				"spring.jpa.properties.hibernate.cache.use_query_cache=${spring.jpa.properties.hibernate.cache.use_second_level_cache}",
				"spring.jpa.properties.cache.ttl=10m", "spring.jpa.properties.cache.size=10000",
				"spring.jpa.properties.hibernate.cache.region.factory_class=com.example.demo.config.CacheRegionFactory");
		// With both, Redis is used
		assertProperties("cache-redis")
			.contains("spring.jpa.properties.cache.url=${REDIS_URL:redis://localhost:6379}",
					"spring.jpa.properties.hibernate.javax.cache.provider=org.redisson.jcache.JCachingProvider")
			.noneMatch((line) -> line.contains("cache.size"));
	}

	@Test
	void mongodbNeedsNoDataSource() {
		this.description.setArtifactId("my-library");
		assertProperties("data-mongodb")
			.contains("spring.mongodb.uri=${MONGODB_URI:mongodb://localhost:27017/my_library}",
					"spring.mongodb.representation.uuid=standard")
			.noneMatch((line) -> line.contains("datasource"));
		assertProperties("data-jpa").contains("spring.datasource.url=${JDBC_DATABASE_URL}")
			.anyMatch((line) -> line.startsWith("spring.mongodb.uri="));
	}

	@Test
	void mongodbHasOtherSettingsInSpringBoot3() {
		this.platformVersion = "3.5.9";
		assertProperties("data-mongodb").contains("spring.data.mongodb.uuid-representation=standard")
			.anyMatch((line) -> line.startsWith("spring.data.mongodb.uri="));
	}

	private ListAssert<String> assertProperties(String dependency) {
		this.description.addDependency(dependency, Dependency.withCoordinates("com.example", dependency));
		this.description.setLanguage(new JavaLanguage());
		this.description.setBuildSystem(new MavenBuildSystem());
		this.description.setPlatformVersion(Version.parse(this.platformVersion));
		return assertThat(new ProjectAssetTester().withIndentingWriterFactory()
			.withConfiguration(ApplicationPropertiesProjectGenerationConfiguration.class,
					SourceCodeProjectGenerationConfiguration.class, JavaProjectGenerationConfiguration.class)
			.withDirectory(this.directory)
			.generate(this.description)).textFile("src/main/resources/application.properties").lines();
	}

}
