package io.spring.initializr.generator.spring.code.java;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link Theme}. The tests of start.spring.io have the same palettes and the same texts.
 */
class ThemeTests {

    @Test
    void lightPalette() {
        assertThat(new Theme(List.of("#16324f", "#1f7a6d", "#f4f2ec"))).hasToString("""
                :root {
                  --navbar: #16324f;
                  --on-navbar: #ffffff;
                  --primary: #1f7a6d;
                  --primary-hover: #1a685d;
                  --on-primary: #ffffff;
                  --accent: #1f7a6d;
                  --on-accent: #ffffff;
                  --highlight: #16324f;
                  --on-highlight: #ffffff;
                  --page: #f4f2ec;
                  --surface: #ffffff;
                  --ink: #1c1f23;
                  --muted: color-mix(in srgb, var(--ink) 70%, var(--surface));
                  --line: color-mix(in srgb, var(--ink) 16%, var(--surface));
                  --link: #1f7a6d;
                  --danger: #b3261e;
                  color-scheme: light;
                }
                """);
    }

    @Test
    void darkPaletteWithAccents() {
        assertThat(new Theme(List.of("#0b132b", "#3a506b", "#1c2541", "#ffd166", "#5bc0be"))).hasToString("""
                :root {
                  --navbar: #0b132b;
                  --on-navbar: #ffffff;
                  --primary: #3a506b;
                  --primary-hover: #31445b;
                  --on-primary: #ffffff;
                  --accent: #ffd166;
                  --on-accent: #000000;
                  --highlight: #5bc0be;
                  --on-highlight: #000000;
                  --page: #1c2541;
                  --surface: #2c344e;
                  --ink: #f4f5f6;
                  --muted: color-mix(in srgb, var(--ink) 70%, var(--surface));
                  --line: color-mix(in srgb, var(--ink) 16%, var(--surface));
                  --link: #97a2b1;
                  --danger: #ffb4ab;
                  color-scheme: dark;
                }
                """);
    }

    @Test
    void paletteThatIsHardToReadOnIsAdjusted() {
        assertThat(new Theme(List.of("#ffd166", "#5bc0be", "#8ecae6")).toString()).contains("  --on-navbar: #000000;",
                "  --primary-hover: #74c9c8;", "  --on-primary: #000000;", "  --page: #eef7fb;", "  --link: #367171;");
    }

}
