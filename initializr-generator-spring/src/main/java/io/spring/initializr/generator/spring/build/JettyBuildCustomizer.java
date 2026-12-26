package io.spring.initializr.generator.spring.build;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.spring.initializr.generator.buildsystem.Build;
import io.spring.initializr.generator.buildsystem.Dependency;
import io.spring.initializr.generator.buildsystem.Dependency.Exclusion;
import io.spring.initializr.generator.buildsystem.DependencyContainer;
import io.spring.initializr.generator.buildsystem.DependencyScope;
import io.spring.initializr.generator.buildsystem.gradle.GradleBuild;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.generator.project.WebServer;

import org.springframework.core.Ordered;

/**
 * A {@link BuildCustomizer} that puts Jetty in the place of Tomcat. With both of them,
 * Spring Boot would use Tomcat.
 */
class JettyBuildCustomizer implements BuildCustomizer<Build> {

	private static final Exclusion TOMCAT = new Exclusion("org.springframework.boot", "spring-boot-starter-tomcat");

	// All that bring Tomcat, of the dependencies that a project can have
	private static final Set<String> STARTERS = Set.of("spring-boot-starter-web", "spring-boot-starter-webmvc",
			"spring-boot-starter-data-rest", "spring-boot-starter-hateoas", "spring-boot-starter-jersey",
			"spring-boot-starter-oauth2-authorization-server",
			"spring-boot-starter-security-oauth2-authorization-server", "spring-boot-starter-web-services",
			"spring-boot-starter-webservices", "spring-boot-starter-websocket", "spring-ai-starter-mcp-server-webmvc");

	private final ProjectDescription description;

	JettyBuildCustomizer(ProjectDescription description) {
		this.description = description;
	}

	@Override
	public void customize(Build build) {
		if (this.description.getWebServer() != WebServer.JETTY) {
			return;
		}
		DependencyContainer dependencies = build.dependencies();
		List<String> ids = dependencies.ids()
			.filter((id) -> STARTERS.contains(dependencies.get(id).getArtifactId()))
			.toList();
		ids.forEach((id) -> {
			Dependency dependency = dependencies.get(id);
			Set<Exclusion> exclusions = new LinkedHashSet<>(dependency.getExclusions());
			exclusions.add(TOMCAT);
			dependencies.add(id, Dependency.from(dependency).exclusions(exclusions));
		});
		// A war has it already, but with Gradle only at run time, and the compiler needs its servlet API
		if (!ids.isEmpty() && (!dependencies.has("jetty") || build instanceof GradleBuild)) {
			dependencies.add("jetty-starter", "org.springframework.boot", "spring-boot-starter-jetty",
					DependencyScope.COMPILE);
		}
	}

	@Override
	public int getOrder() {
		return Ordered.LOWEST_PRECEDENCE;
	}

}
