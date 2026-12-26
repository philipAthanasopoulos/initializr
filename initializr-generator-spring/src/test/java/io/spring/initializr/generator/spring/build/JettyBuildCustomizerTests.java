package io.spring.initializr.generator.spring.build;

import java.util.List;

import io.spring.initializr.generator.buildsystem.Build;
import io.spring.initializr.generator.buildsystem.Dependency.Exclusion;
import io.spring.initializr.generator.buildsystem.DependencyScope;
import io.spring.initializr.generator.buildsystem.gradle.GradleBuild;
import io.spring.initializr.generator.buildsystem.maven.MavenBuild;
import io.spring.initializr.generator.project.MutableProjectDescription;
import io.spring.initializr.generator.project.WebServer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link JettyBuildCustomizer}.
 */
class JettyBuildCustomizerTests {

	private static final Exclusion TOMCAT = new Exclusion("org.springframework.boot", "spring-boot-starter-tomcat");

	@Test
	void jettyTakesThePlaceOfTomcatEverywhere() {
		Build build = customize(new MavenBuild(), WebServer.JETTY, "spring-boot-starter-webmvc",
				"spring-ai-starter-mcp-server-webmvc", "spring-boot-starter-data-jpa");
		for (String starter : List.of("spring-boot-starter-webmvc", "spring-ai-starter-mcp-server-webmvc")) {
			assertThat(build.dependencies().get(starter).getExclusions()).containsExactly(TOMCAT);
		}
		assertThat(build.dependencies().get("spring-boot-starter-data-jpa").getExclusions()).isEmpty();
		assertThat(build.dependencies().get("jetty-starter").getArtifactId()).isEqualTo("spring-boot-starter-jetty");
		assertThat(build.dependencies().get("jetty-starter").getScope()).isEqualTo(DependencyScope.COMPILE);
	}

	@Test
	void tomcatNeedsNoChange() {
		Build build = customize(new MavenBuild(), WebServer.TOMCAT, "spring-boot-starter-webmvc");
		assertThat(build.dependencies().ids()).containsExactly("spring-boot-starter-webmvc");
		assertThat(build.dependencies().get("spring-boot-starter-webmvc").getExclusions()).isEmpty();
	}

	@Test
	void applicationWithoutWebHasNoServer() {
		Build build = customize(new MavenBuild(), WebServer.JETTY, "spring-boot-starter-data-jpa");
		assertThat(build.dependencies().ids()).containsExactly("spring-boot-starter-data-jpa");
	}

	@Test
	void onlyTheCompilerOfGradleNeedsJettyNextToThatOfAWar() {
		Build maven = new MavenBuild();
		Build gradle = new GradleBuild();
		for (Build build : List.of(maven, gradle)) {
			build.dependencies()
				.add("jetty", "org.springframework.boot", "spring-boot-starter-jetty",
						DependencyScope.PROVIDED_RUNTIME);
			customize(build, WebServer.JETTY, "spring-boot-starter-webmvc");
		}
		assertThat(maven.dependencies().has("jetty-starter")).isFalse();
		assertThat(gradle.dependencies().has("jetty-starter")).isTrue();
	}

	private Build customize(Build build, WebServer webServer, String... starters) {
		for (String starter : starters) {
			build.dependencies().add(starter, "org.springframework.boot", starter, DependencyScope.COMPILE);
		}
		MutableProjectDescription description = new MutableProjectDescription();
		description.setWebServer(webServer);
		new JettyBuildCustomizer(description).customize(build);
		return build;
	}

}
