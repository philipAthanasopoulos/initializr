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

import java.util.Objects;
import java.util.Set;

import io.spring.initializr.generator.condition.ConditionalOnRequestedDependency;
import io.spring.initializr.generator.project.Database;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.ProjectGenerationConfiguration;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;

/**
 * Configuration for application properties related contributions to a generated project.
 *
 * @author Moritz Halbritter
 */
@ProjectGenerationConfiguration
public class ApplicationPropertiesProjectGenerationConfiguration {

	@Bean
	ApplicationProperties applicationProperties(ObjectProvider<ApplicationPropertiesCustomizer> customizers) {
		ApplicationProperties properties = new ApplicationProperties();
		customizers.orderedStream().forEach((customizer) -> customizer.customize(properties));
		return properties;
	}

	@Bean
	ApplicationPropertiesContributor applicationPropertiesContributor(ApplicationProperties applicationProperties,
			ProjectDescription description) {
		Set<String> dependencies = description.getRequestedDependencies().keySet();
		return new ApplicationPropertiesContributor(applicationProperties,
				dependencies.contains("data-jpa") || !dependencies.contains(Database.MONGODB.getId()));
	}

	@Bean
	@ConditionalOnRequestedDependency("sqlite")
	ApplicationPropertiesCustomizer sqliteApplicationPropertiesCustomizer(ProjectDescription description) {
		return (properties) -> {
			// SQLite lets one transaction write at a time. With one connection the others
			// wait, instead of failing.
			if (description.isTransactional()) {
				properties.add("spring.datasource.hikari.maximum-pool-size", 1);
			}
		};
	}

	@Bean
	@ConditionalOnRequestedDependency("spring-ai-mcp-server")
	ApplicationPropertiesCustomizer mcpServerApplicationPropertiesCustomizer(ProjectDescription description) {
		return (properties) -> {
			properties.add("spring.ai.mcp.server.protocol", "streamable");
			properties.add("spring.ai.mcp.server.type", "SYNC");
			properties.add("spring.ai.mcp.server.name",
					Objects.requireNonNullElse(description.getArtifactId(), "mcp-server"));
		};
	}

}
