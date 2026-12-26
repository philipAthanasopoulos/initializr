package io.spring.initializr.generator.project;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Tests for {@link Logo}.
 */
class LogoTests {

	@Test
	void logoIsReadFromItsUrl() {
		byte[] svg = "<svg/>".getBytes(StandardCharsets.UTF_8);
		Logo logo = Logo.of("data:image/svg+xml;base64," + Base64.getEncoder().encodeToString(svg));
		assertThat(logo.extension()).isEqualTo("svg");
		assertThat(logo.content()).isEqualTo(svg);
		assertThat(Logo.of("data:image/png;base64,iVBORw0KGgo=").extension()).isEqualTo("png");
	}

	@ParameterizedTest
	@ValueSource(strings = { "logo.png", "https://example.com/logo.png", "data:image/gif;base64,R0lGODlh",
			"data:text/html;base64,PGI+", "data:image/svg+xml,<svg/>", ",", "" })
	void logoOfAnotherKindIsRefused(String url) {
		assertThatIllegalArgumentException().isThrownBy(() -> Logo.of(url))
			.withMessage("The logo has to be a PNG or an SVG, written like 'data:image/png;base64,...'");
	}

	@Test
	void logoThatIsBrokenOrTooLargeIsRefused() {
		assertThatIllegalArgumentException().isThrownBy(() -> Logo.of("data:image/png;base64,<>"))
			.withMessage("The logo is not valid base64");
		assertThatIllegalArgumentException()
			.isThrownBy(() -> Logo.of("data:image/png;base64," + "A".repeat(2_000_000)))
			.withMessage("The logo is too large, it can have up to 1.5 MB");
	}

}
