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

package io.spring.initializr.web.project;

import io.spring.initializr.generator.project.Architecture;
import io.spring.initializr.generator.project.AssociationDescription;
import io.spring.initializr.generator.project.CloudProvider;
import io.spring.initializr.generator.project.CssLibrary;
import io.spring.initializr.generator.project.DomainClassDescription;
import io.spring.initializr.generator.project.Frontend;
import io.spring.initializr.generator.project.IdStrategy;
import io.spring.initializr.generator.project.LockingType;
import io.spring.initializr.generator.project.PackageStructure;
import io.spring.initializr.generator.project.WebServer;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * The base settings of a project request. Only these can be bound by user's input.
 *
 * @author Stephane Nicoll
 */
public class ProjectRequest {

    private List<String> dependencies = new ArrayList<>();

    private String name;

    private String type;

    private String description;

    private String groupId;

    private String artifactId;

    private String version;

    private String bootVersion;

    private String packaging;

    private String applicationName;

    private String language;

    private String packageName;

    private String javaVersion;

    // The base directory to create in the archive - no baseDir by default
    private String baseDir;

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

    private List<String> palette = new ArrayList<>();

    // A data URL
    private String logo;

    public List<DomainClassDescription> getDomainClassDescriptions() {
        return domainClassDescriptions;
    }

    public void setDomainClassDescriptions(List<DomainClassDescription> domainClassDescriptions) {
        this.domainClassDescriptions = domainClassDescriptions;
    }


    public List<String> getDependencies() {
        return this.dependencies;
    }

    public void setDependencies(List<String> dependencies) {
        this.dependencies = dependencies;
    }

    public String getName() {
        return this.name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getType() {
        return this.type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getDescription() {
        return this.description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getGroupId() {
        return this.groupId;
    }

    public void setGroupId(String groupId) {
        this.groupId = groupId;
    }

    public String getArtifactId() {
        return this.artifactId;
    }

    public void setArtifactId(String artifactId) {
        this.artifactId = artifactId;
    }

    public String getVersion() {
        return this.version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getBootVersion() {
        return this.bootVersion;
    }

    public void setBootVersion(String bootVersion) {
        this.bootVersion = bootVersion;
    }

    public String getPackaging() {
        return this.packaging;
    }

    public void setPackaging(String packaging) {
        this.packaging = packaging;
    }

    public String getApplicationName() {
        return this.applicationName;
    }

    public void setApplicationName(String applicationName) {
        this.applicationName = applicationName;
    }

    public String getLanguage() {
        return this.language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getPackageName() {
        if (StringUtils.hasText(this.packageName)) {
            return this.packageName;
        }
        if (StringUtils.hasText(this.groupId) && StringUtils.hasText(this.artifactId)) {
            return getGroupId() + "." + getArtifactId();
        }
        return null;
    }

    public void setPackageName(String packageName) {
        this.packageName = packageName;
    }

    public String getJavaVersion() {
        return this.javaVersion;
    }

    public void setJavaVersion(String javaVersion) {
        this.javaVersion = javaVersion;
    }

    public String getBaseDir() {
        return this.baseDir;
    }

    public void setBaseDir(String baseDir) {
        this.baseDir = baseDir;
    }

    public List<AssociationDescription> getAssociationDescriptions() {
        return associationDescriptions;
    }

    public void setAssociationDescriptions(List<AssociationDescription> associationDescriptions) {
        this.associationDescriptions = associationDescriptions;
    }

    public boolean isTransactional() {
        return this.transactional;
    }

    public void setTransactional(boolean transactional) {
        this.transactional = transactional;
    }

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

    public CloudProvider getCloud() {
        return this.cloud;
    }

    public void setCloud(CloudProvider cloud) {
        this.cloud = cloud;
    }

    public String getDatabaseVersion() {
        return this.databaseVersion;
    }

    public void setDatabaseVersion(String databaseVersion) {
        this.databaseVersion = databaseVersion;
    }

    public String getMongodbVersion() {
        return this.mongodbVersion;
    }

    public void setMongodbVersion(String mongodbVersion) {
        this.mongodbVersion = mongodbVersion;
    }

    public WebServer getWebServer() {
        return this.webServer;
    }

    public void setWebServer(WebServer webServer) {
        this.webServer = webServer;
    }

    public PackageStructure getPackageStructure() {
        return this.packageStructure;
    }

    public void setPackageStructure(PackageStructure packageStructure) {
        this.packageStructure = packageStructure;
    }

    public Architecture getArchitecture() {
        return this.architecture;
    }

    public void setArchitecture(Architecture architecture) {
        this.architecture = architecture;
    }

    public Frontend getFrontend() {
        return this.frontend;
    }

    public void setFrontend(Frontend frontend) {
        this.frontend = frontend;
    }

    public CssLibrary getCssLibrary() {
        return this.cssLibrary;
    }

    public void setCssLibrary(CssLibrary cssLibrary) {
        this.cssLibrary = cssLibrary;
    }

    public List<String> getPalette() {
        return this.palette;
    }

    public void setPalette(List<String> palette) {
        this.palette = palette;
    }

    public String getLogo() {
        return this.logo;
    }

    public void setLogo(String logo) {
        this.logo = logo;
    }
}
