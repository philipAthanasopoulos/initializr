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
 * Tests for the SQLite support in {@link BuildProjectGenerationConfiguration}.
 */
class SqliteDialectBuildCustomizerTests {

	@Test
	void addsDialectWithJpa() {
		assertThat(customize("data-jpa").dependencies().has("hibernate-community-dialects")).isTrue();
	}

	@Test
	void addsNothingWithoutJpa() {
		assertThat(customize("web").dependencies().has("hibernate-community-dialects")).isFalse();
	}

	private MavenBuild customize(String dependency) {
		MavenBuild build = new MavenBuild();
		build.dependencies().add(dependency, Dependency.withCoordinates("com.example", dependency));
		new BuildProjectGenerationConfiguration().sqliteDialectBuildCustomizer().customize(build);
		return build;
	}

}
