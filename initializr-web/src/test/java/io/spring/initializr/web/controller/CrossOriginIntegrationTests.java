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

package io.spring.initializr.web.controller;

import java.net.URI;

import io.spring.initializr.web.AbstractFullStackInitializrIntegrationTests;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for the sites that may call the API from a browser.
 */
@ActiveProfiles("test-default")
@TestPropertySource(properties = "initializr.cors.allowed-origins=https://one.example, https://two.example")
class CrossOriginIntegrationTests extends AbstractFullStackInitializrIntegrationTests {

	@Autowired
	private TestRestTemplate rest;

	@ParameterizedTest
	@ValueSource(strings = { "/", "/metadata/client", "/starter.zip" })
	void onlyConfiguredOriginsAreAllowed(String path) {
		for (String origin : new String[] { "https://one.example", "https://two.example" }) {
			ResponseEntity<byte[]> response = get(path, origin);
			assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
			assertThat(response.getHeaders().getAccessControlAllowOrigin()).isEqualTo(origin);
		}
		assertThat(get(path, "https://other.example").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
	}

	@Test
	void browsersMayPostJson() {
		ResponseEntity<Void> response = this.rest.exchange(RequestEntity.options(URI.create(createUrl("/projects")))
			.header("Origin", "https://one.example")
			.header("Access-Control-Request-Method", "POST")
			.header("Access-Control-Request-Headers", "content-type")
			.build(), Void.class);
		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(response.getHeaders().getAccessControlAllowOrigin()).isEqualTo("https://one.example");
		assertThat(response.getHeaders().getAccessControlAllowHeaders()).containsExactly("content-type");
	}

	private ResponseEntity<byte[]> get(String path, String origin) {
		return this.rest.exchange(RequestEntity.get(URI.create(createUrl(path))).header("Origin", origin).build(),
				byte[].class);
	}

}
