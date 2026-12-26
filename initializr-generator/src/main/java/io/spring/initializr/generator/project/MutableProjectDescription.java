/*
 * Copyright 2012-2019 the original author or authors.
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

package io.spring.initializr.generator.project;

import io.spring.initializr.generator.buildsystem.BuildSystem;
import io.spring.initializr.generator.buildsystem.Dependency;
import io.spring.initializr.generator.language.Language;
import io.spring.initializr.generator.packaging.Packaging;
import io.spring.initializr.generator.version.Version;
import org.springframework.util.StringUtils;

import java.util.*;

/**
 * A mutable implementation of {@link ProjectDescription}.
 *
 * @author Andy Wilkinson
 */
public class MutableProjectDescription implements ProjectDescription {

    private Version platformVersion;

    private BuildSystem buildSystem;

    private Packaging packaging;

    private Language language;

    private final Map<String, Dependency> requestedDependencies = new LinkedHashMap<>();

    private String groupId;

    private String artifactId;

    private String version;

    private String name;

    private String description;

    private String applicationName;

    private String packageName;

    private String baseDirectory;

    private List<DomainClassDescription> domainClassDescriptions = new ArrayList<>();

    private List<AssociationDescription> associationDescriptions = new ArrayList<>();

    private boolean transactional;

    private LockingType locking = LockingType.NONE;

    private IdStrategy idStrategy = IdStrategy.AUTO;

    private CloudProvider cloud = CloudProvider.NONE;

    private String databaseVersion;

    private String mongodbVersion;

    private WebServer webServer = WebServer.TOMCAT;

    private PackageStructure packageStructure = PackageStructure.BY_LAYER;

    private Architecture architecture = Architecture.LAYERED;

    private Frontend frontend = Frontend.THYMELEAF;

    private CssLibrary cssLibrary = CssLibrary.TAILWIND;

    private List<String> palette = List.of("#16324f", "#1f7a6d", "#f4f2ec");

    private Logo logo;


    public void setDomainClassDescriptions(List<DomainClassDescription> domainClassDescriptions) {
        this.domainClassDescriptions = domainClassDescriptions;
    }

    /**
     * Creates a new instance.
     */
    public MutableProjectDescription() {
    }

    /**
     * Create a new instance with the state of the specified {@code source}.
     *
     * @param source the source description to initialize this instance with
     */
    protected MutableProjectDescription(MutableProjectDescription source) {
        this.platformVersion = source.getPlatformVersion();
        this.buildSystem = source.getBuildSystem();
        this.packaging = source.getPackaging();
        this.language = source.getLanguage();
        this.requestedDependencies.putAll(source.getRequestedDependencies());
        this.groupId = source.getGroupId();
        this.artifactId = source.getArtifactId();
        this.version = source.getVersion();
        this.name = source.getName();
        this.description = source.getDescription();
        this.applicationName = source.getApplicationName();
        this.packageName = source.getPackageName();
        this.baseDirectory = source.getBaseDirectory();
        this.domainClassDescriptions = source.getDomainClassDescriptions();
        this.associationDescriptions = source.getAssotiationDescriptions();
        this.transactional = source.isTransactional();
        this.locking = source.getLocking();
        this.idStrategy = source.getIdStrategy();
        this.cloud = source.getCloud();
        this.databaseVersion = source.getDatabaseVersion();
        this.mongodbVersion = source.getMongodbVersion();
        this.webServer = source.getWebServer();
        this.packageStructure = source.getPackageStructure();
        this.architecture = source.getArchitecture();
        this.frontend = source.getFrontend();
        this.cssLibrary = source.getCssLibrary();
        this.palette = source.getPalette();
        this.logo = source.getLogo();
    }

    @Override
    public MutableProjectDescription createCopy() {
        return new MutableProjectDescription(this);
    }

    @Override
    public Version getPlatformVersion() {
        return this.platformVersion;
    }

    /**
     * Sets the platform version.
     *
     * @param platformVersion the platform version
     */
    public void setPlatformVersion(Version platformVersion) {
        this.platformVersion = platformVersion;
    }

    @Override
    public BuildSystem getBuildSystem() {
        return this.buildSystem;
    }

    /**
     * Sets the build system.
     *
     * @param buildSystem the build system
     */
    public void setBuildSystem(BuildSystem buildSystem) {
        this.buildSystem = buildSystem;
    }

    @Override
    public Packaging getPackaging() {
        return this.packaging;
    }

    /**
     * Sets the packaging.
     *
     * @param packaging the packaging
     */
    public void setPackaging(Packaging packaging) {
        this.packaging = packaging;
    }

    @Override
    public Language getLanguage() {
        return this.language;
    }

    /**
     * Sets the language.
     *
     * @param language the language
     */
    public void setLanguage(Language language) {
        this.language = language;
    }

    /**
     * Adds the given dependency.
     *
     * @param id         the id
     * @param dependency the dependency
     * @return the added dependency
     */
    public Dependency addDependency(String id, Dependency dependency) {
        return this.requestedDependencies.put(id, dependency);
    }

    /**
     * Adds the given dependency.
     *
     * @param id      the id
     * @param builder the dependency builder
     * @return the added dependency
     */
    public Dependency addDependency(String id, Dependency.Builder<?> builder) {
        return addDependency(id, builder.build());
    }

    /**
     * Removes the dependency with the given id.
     *
     * @param id the id
     * @return the removed dependency
     */
    public Dependency removeDependency(String id) {
        return this.requestedDependencies.remove(id);
    }

    @Override
    public Map<String, Dependency> getRequestedDependencies() {
        return Collections.unmodifiableMap(this.requestedDependencies);
    }

    @Override
    public String getGroupId() {
        return this.groupId;
    }

    /**
     * Sets the group id.
     *
     * @param groupId the group id
     */
    public void setGroupId(String groupId) {
        this.groupId = groupId;
    }

    @Override
    public String getArtifactId() {
        return this.artifactId;
    }

    /**
     * Sets the artifact id.
     *
     * @param artifactId the artifact id
     */
    public void setArtifactId(String artifactId) {
        this.artifactId = artifactId;
    }

    @Override
    public String getVersion() {
        return this.version;
    }

    /**
     * Sets the version.
     *
     * @param version the version
     */
    public void setVersion(String version) {
        this.version = version;
    }

    @Override
    public String getName() {
        return this.name;
    }

    /**
     * Sets the name.
     *
     * @param name the name
     */
    public void setName(String name) {
        this.name = name;
    }

    @Override
    public String getDescription() {
        return this.description;
    }

    /**
     * Sets the description.
     *
     * @param description the description
     */
    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public String getApplicationName() {
        return this.applicationName;
    }

    /**
     * Sets the application name.
     *
     * @param applicationName the application name
     */
    public void setApplicationName(String applicationName) {
        this.applicationName = applicationName;
    }

    @Override
    public String getPackageName() {
        if (StringUtils.hasText(this.packageName)) {
            return this.packageName;
        }
        if (StringUtils.hasText(this.groupId) && StringUtils.hasText(this.artifactId)) {
            return this.groupId + "." + this.artifactId;
        }
        return null;
    }

    /**
     * Sets the package name.
     *
     * @param packageName the package name
     */
    public void setPackageName(String packageName) {
        this.packageName = packageName;
    }

    @Override
    public String getBaseDirectory() {
        return this.baseDirectory;
    }

    @Override
    public List<DomainClassDescription> getDomainClassDescriptions() {
        return this.domainClassDescriptions;
    }

    @Override
    public List<AssociationDescription> getAssotiationDescriptions() {
        return this.associationDescriptions;
    }

    public void setAssociationDescriptions(List<AssociationDescription> associationDescriptions) {
        this.associationDescriptions = associationDescriptions;
    }

    @Override
    public boolean isTransactional() {
        // A pessimistic lock is held until the end of a transaction, so it needs one
        return this.transactional || this.locking == LockingType.PESSIMISTIC;
    }

    public void setTransactional(boolean transactional) {
        this.transactional = transactional;
    }

    @Override
    public LockingType getLocking() {
        return this.locking;
    }

    public void setLocking(LockingType locking) {
        this.locking = locking;
    }

    public IdStrategy getIdStrategy() {
        return this.idStrategy;
    }

    public void setIdStrategy(IdStrategy idStrategy) {
        this.idStrategy = idStrategy;
    }

    @Override
    public CloudProvider getCloud() {
        return this.cloud;
    }

    public void setCloud(CloudProvider cloud) {
        this.cloud = cloud;
    }

    @Override
    public String getDatabaseVersion() {
        return this.databaseVersion;
    }

    public void setDatabaseVersion(String databaseVersion) {
        this.databaseVersion = databaseVersion;
    }

    @Override
    public String getMongodbVersion() {
        return this.mongodbVersion;
    }

    public void setMongodbVersion(String mongodbVersion) {
        this.mongodbVersion = mongodbVersion;
    }

    @Override
    public WebServer getWebServer() {
        return this.webServer;
    }

    public void setWebServer(WebServer webServer) {
        this.webServer = webServer;
    }

    @Override
    public PackageStructure getPackageStructure() {
        return this.packageStructure;
    }

    public void setPackageStructure(PackageStructure packageStructure) {
        this.packageStructure = packageStructure;
    }

    @Override
    public Architecture getArchitecture() {
        return this.architecture;
    }

    public void setArchitecture(Architecture architecture) {
        this.architecture = architecture;
    }

    @Override
    public Frontend getFrontend() {
        return this.frontend;
    }

    public void setFrontend(Frontend frontend) {
        this.frontend = frontend;
    }

    @Override
    public CssLibrary getCssLibrary() {
        return this.cssLibrary;
    }

    public void setCssLibrary(CssLibrary cssLibrary) {
        this.cssLibrary = cssLibrary;
    }

    @Override
    public List<String> getPalette() {
        return this.palette;
    }

    public void setPalette(List<String> palette) {
        this.palette = palette;
    }

    @Override
    public Logo getLogo() {
        return this.logo;
    }

    public void setLogo(Logo logo) {
        this.logo = logo;
    }

    /**
     * Sets the base directory.
     *
     * @param baseDirectory the base directory
     */
    public void setBaseDirectory(String baseDirectory) {
        this.baseDirectory = baseDirectory;
    }

}
