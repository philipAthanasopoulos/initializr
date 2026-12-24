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

package io.spring.initializr.web.controller;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.spring.initializr.generator.buildsystem.BuildSystem;
import io.spring.initializr.generator.buildsystem.maven.MavenBuildSystem;
import io.spring.initializr.generator.project.ProjectDescription;
import io.spring.initializr.metadata.InitializrMetadata;
import io.spring.initializr.metadata.InitializrMetadataProvider;
import io.spring.initializr.web.project.InvalidProjectRequestException;
import io.spring.initializr.web.project.ProjectGenerationInvoker;
import io.spring.initializr.web.project.ProjectGenerationResult;
import io.spring.initializr.web.project.ProjectRequest;
import org.apache.commons.compress.archivers.ArchiveEntry;
import org.apache.commons.compress.archivers.ArchiveOutputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.UnixStat;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

/**
 * Base {@link RestController} that provides endpoints for project generation.
 *
 * @param <R> the {@link ProjectRequest} type to use to bind request parameters
 * @author Stephane Nicoll
 */
@CrossOrigin(origins = "${initializr.cors.allowed-origins:}")
@RestController
public abstract class ProjectGenerationController<R extends ProjectRequest> {

	private static final Log logger = LogFactory.getLog(ProjectGenerationController.class);

	// A null counts as left out, so it keeps the default. Without setters from getters,
	// clients can't write into the headers that WebProjectRequest collects.
	private static final ObjectMapper objectMapper = JsonMapper.builder()
		.disable(MapperFeature.USE_GETTERS_AS_SETTERS)
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.defaultSetterInfo(JsonSetter.Value.construct(Nulls.SKIP, Nulls.SKIP))
		.build();

	private final InitializrMetadataProvider metadataProvider;

	private final ProjectGenerationInvoker<R> projectGenerationInvoker;

	public ProjectGenerationController(InitializrMetadataProvider metadataProvider,
			ProjectGenerationInvoker<R> projectGenerationInvoker) {
		this.metadataProvider = metadataProvider;
		this.projectGenerationInvoker = projectGenerationInvoker;
	}

	@ModelAttribute
	R projectRequest(@RequestHeader Map<String, String> headers,
			@RequestParam(name = "style", required = false) String style) {
		if (style != null) {
			throw new InvalidProjectRequestException("Dependencies must be specified using 'dependencies'");
		}
		return projectRequest(headers);
	}

	/**
	 * Create an initialized {@link ProjectRequest} instance to use to bind the parameters
	 * of a project generation request.
	 * @param headers the headers of the request
	 * @return a new {@link ProjectRequest} instance
	 */
	public abstract R projectRequest(@RequestHeader Map<String, String> headers);

	protected InitializrMetadata getMetadata() {
		return this.metadataProvider.get();
	}

	// Not with sendError: Spring Boot leaves the message out of its error responses.
	@ExceptionHandler
	public ResponseEntity<Map<String, Object>> invalidProjectRequest(InvalidProjectRequestException ex) {
		HttpStatus status = HttpStatus.BAD_REQUEST;
		return ResponseEntity.status(status)
			.contentType(MediaType.APPLICATION_JSON)
			.body(Map.of("status", status.value(), "error", status.getReasonPhrase(), "message", ex.getMessage()));
	}

	@RequestMapping(path = { "/pom", "/pom.xml" }, method = { RequestMethod.GET, RequestMethod.POST })
	public ResponseEntity<byte[]> pom(R request) {
		request.setType("maven-build");
		byte[] mavenPom = this.projectGenerationInvoker.invokeBuildGeneration(request);
		return createResponseEntity(mavenPom, "application/octet-stream", "pom.xml");
	}

	@RequestMapping(path = { "/build", "/build.gradle" }, method = { RequestMethod.GET, RequestMethod.POST })
	public ResponseEntity<byte[]> gradle(R request) {
		request.setType("gradle-build");
		byte[] gradleBuild = this.projectGenerationInvoker.invokeBuildGeneration(request);
		return createResponseEntity(gradleBuild, "application/octet-stream", "build.gradle");
	}

	/**
	 * Generate a project from its description in JSON. What the description leaves out
	 * gets the defaults of the metadata.
	 * @param headers the headers of the request
	 * @param description the JSON description, with the properties of the
	 * {@link ProjectRequest} type
	 * @return the project as a zip archive
	 * @throws IOException if the request can't be read or the archive can't be written
	 */
	@PostMapping(path = "/projects", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<byte[]> project(@RequestHeader Map<String, String> headers, InputStream description)
			throws IOException {
		R request = projectRequest(headers);
		try {
			JsonNode json = objectMapper.readTree(description);
			// Jackson ignores anything else when it updates an object.
			if (!json.isObject()) {
				throw new InvalidProjectRequestException("Invalid project description: expected a JSON object");
			}
			objectMapper.readerForUpdating(request).readValue(json);
		}
		catch (JsonProcessingException ex) {
			throw new InvalidProjectRequestException("Invalid project description: " + ex.getOriginalMessage());
		}
		return createZip(request);
	}

	/**
	 * Generate a zip archive from request parameters.
	 * @param request the request bound from the parameters
	 * @return the project as a zip archive
	 * @throws IOException if the archive can't be written
	 * @deprecated in favor of {@link #project(Map, InputStream)}
	 */
	@Deprecated
	@RequestMapping(path = "/starter.zip", method = { RequestMethod.GET, RequestMethod.POST })
	public ResponseEntity<byte[]> springZip(R request) throws IOException {
		return createZip(request);
	}

	private ResponseEntity<byte[]> createZip(R request) throws IOException {
		ProjectGenerationResult result = this.projectGenerationInvoker.invokeProjectStructureGeneration(request);
		Path archive = createArchive(result, "zip", ZipArchiveOutputStream::new, ZipArchiveEntry::new,
				ZipArchiveEntry::setUnixMode);
		return upload(archive, result.getRootDirectory(),
				generateFileName(result.getProjectDescription().getArtifactId(), "zip"), "application/zip");
	}

	/**
	 * Generate a tgz archive from request parameters.
	 * @param request the request bound from the parameters
	 * @return the project as a tgz archive
	 * @throws IOException if the archive can't be written
	 * @deprecated in favor of {@link #project(Map, InputStream)}
	 */
	@Deprecated
	@RequestMapping(path = "/starter.tgz", method = { RequestMethod.GET, RequestMethod.POST },
			produces = "application/x-compress")
	public ResponseEntity<byte[]> springTgz(R request) throws IOException {
		ProjectGenerationResult result = this.projectGenerationInvoker.invokeProjectStructureGeneration(request);
		Path archive = createArchive(result, "tar.gz", this::createTarArchiveOutputStream, TarArchiveEntry::new,
				TarArchiveEntry::setMode);
		return upload(archive, result.getRootDirectory(),
				generateFileName(result.getProjectDescription().getArtifactId(), "tar.gz"), "application/x-compress");
	}

	private TarArchiveOutputStream createTarArchiveOutputStream(OutputStream output) {
		try {
			TarArchiveOutputStream out = new TarArchiveOutputStream(new GzipCompressorOutputStream(output));
			out.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX);
			out.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
			return out;
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private <T extends ArchiveEntry> Path createArchive(ProjectGenerationResult result, String fileExtension,
			Function<OutputStream, ? extends ArchiveOutputStream<T>> archiveOutputStream,
			BiFunction<File, String, T> archiveEntry, BiConsumer<T, Integer> setMode) throws IOException {
		Path archive = this.projectGenerationInvoker.createDistributionFile(result.getRootDirectory(),
				"." + fileExtension);
		String wrapperScript = getWrapperScript(result.getProjectDescription());
		try (ArchiveOutputStream<T> output = archiveOutputStream.apply(Files.newOutputStream(archive))) {
			Stream<Path> files = Files.walk(result.getRootDirectory());
			try (files) {
				files.filter((path) -> !result.getRootDirectory().equals(path)).forEach((path) -> {
					try {
						String entryName = getEntryName(result.getRootDirectory(), path);
						T entry = archiveEntry.apply(path.toFile(), entryName);
						setMode.accept(entry, getUnixMode(wrapperScript, entryName, path));
						output.putArchiveEntry(entry);
						if (!Files.isDirectory(path)) {
							Files.copy(path, output);
						}
						output.closeArchiveEntry();
					}
					catch (IOException ex) {
						throw new IllegalStateException(ex);
					}
				});
			}
		}
		return archive;
	}

	private String getEntryName(Path root, Path path) {
		String entryName = root.relativize(path).toString().replace('\\', '/');
		if (Files.isDirectory(path)) {
			entryName += "/";
		}
		return entryName;
	}

	private int getUnixMode(String wrapperScript, String entryName, Path path) {
		if (Files.isDirectory(path)) {
			return UnixStat.DIR_FLAG | UnixStat.DEFAULT_DIR_PERM;
		}
		return UnixStat.FILE_FLAG | (entryName.equals(wrapperScript) ? 0755 : UnixStat.DEFAULT_FILE_PERM);
	}

	private String generateFileName(String artifactId, String extension) {
		String candidate = (StringUtils.hasText(artifactId) ? artifactId
				: this.metadataProvider.get().getArtifactId().getContent());
		return URLEncoder.encode(candidate, StandardCharsets.UTF_8) + "." + extension;
	}

	private static String getWrapperScript(ProjectDescription description) {
		BuildSystem buildSystem = description.getBuildSystem();
		String script = buildSystem.id().equals(MavenBuildSystem.ID) ? "mvnw" : "gradlew";
		return (description.getBaseDirectory() != null) ? description.getBaseDirectory() + "/" + script : script;
	}

	private ResponseEntity<byte[]> upload(Path archive, Path dir, String fileName, String contentType)
			throws IOException {
		byte[] bytes = Files.readAllBytes(archive);
		logger.info(String.format("Uploading: %s (%s bytes)", archive, bytes.length));
		ResponseEntity<byte[]> result = createResponseEntity(bytes, contentType, fileName);
		this.projectGenerationInvoker.cleanTempFiles(dir);
		return result;
	}

	private ResponseEntity<byte[]> createResponseEntity(byte[] content, String contentType, String fileName) {
		String contentDispositionValue = "attachment; filename=\"" + fileName + "\"";
		return ResponseEntity.ok()
			.header("Content-Type", contentType)
			.header("Content-Disposition", contentDispositionValue)
			.body(content);
	}

}
