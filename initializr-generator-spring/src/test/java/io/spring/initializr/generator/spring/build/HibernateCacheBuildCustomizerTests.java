/*
 * Copyright 2012-2020 the original author or authors.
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

package io.spring.initializr.generator.spring.build;

import io.spring.initializr.generator.buildsystem.Dependency;
import io.spring.initializr.generator.buildsystem.maven.MavenBuild;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for the caches in {@link BuildProjectGenerationConfiguration}.
 */
class HibernateCacheBuildCustomizerTests {

	@Test
	void addsHibernateLibraryWithACache() {
		assertThat(isAdded("data-jpa", "cache-caffeine")).isTrue();
		assertThat(isAdded("data-jpa", "cache-redis")).isTrue();
	}

	@Test
	void addsNothingWithoutACacheOrJpa() {
		assertThat(isAdded("data-jpa", "cache")).isFalse();
		assertThat(isAdded("web", "cache-redis")).isFalse();
	}

	private boolean isAdded(String... dependencies) {
		MavenBuild build = new MavenBuild();
		for (String dependency : dependencies) {
			build.dependencies().add(dependency, Dependency.withCoordinates("com.example", dependency));
		}
		new BuildProjectGenerationConfiguration().hibernateCacheBuildCustomizer().customize(build);
		return build.dependencies().has("hibernate-jcache");
	}

}
