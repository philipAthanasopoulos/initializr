package io.spring.initializr.generator.spring.code.java;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * The colors of the pages, made from a palette. start.spring.io calculates the same ones for its previews.
 */
class Theme {

    private static final String WHITE = "#ffffff";
    private static final String BLACK = "#000000";

    private final List<String> palette;

    Theme(List<String> palette) {
        this.palette = palette;
    }

    boolean isDark() {
        return getLuminance(this.palette.get(2)) <= 0.05;
    }

    Map<String, String> getColors() {
        boolean dark = isDark();
        String navbar = this.palette.get(0);
        String primary = this.palette.get(1);
        String third = this.palette.get(2);
        String accent = this.palette.size() > 3 ? this.palette.get(3) : primary;
        String highlight = this.palette.size() > 4 ? this.palette.get(4) : navbar;
        // A color in between is too loud for a whole page
        String page = dark || getLuminance(third) >= 0.7 ? third : mix(third, WHITE, 0.85);
        String surface = dark ? mix(page, WHITE, 0.07) : WHITE;
        String onPrimary = getTextOn(primary);
        String link = primary;
        while (getContrast(link, dark ? surface : page) < 4.5) {
            link = mix(link, dark ? WHITE : BLACK, 0.1);
        }
        Map<String, String> colors = new LinkedHashMap<>();
        colors.put("navbar", navbar);
        colors.put("on-navbar", getTextOn(navbar));
        colors.put("primary", primary);
        // Away from the color of its text, which stays as easy to read
        colors.put("primary-hover", mix(primary, onPrimary.equals(WHITE) ? BLACK : WHITE, 0.15));
        colors.put("on-primary", onPrimary);
        colors.put("accent", accent);
        colors.put("on-accent", getTextOn(accent));
        colors.put("highlight", highlight);
        colors.put("on-highlight", getTextOn(highlight));
        colors.put("page", page);
        colors.put("surface", surface);
        colors.put("ink", dark ? "#f4f5f6" : "#1c1f23");
        colors.put("muted", "color-mix(in srgb, var(--ink) 70%, var(--surface))");
        colors.put("line", "color-mix(in srgb, var(--ink) 16%, var(--surface))");
        colors.put("link", link);
        colors.put("danger", dark ? "#ffb4ab" : "#b3261e");
        return colors;
    }

    /**
     * Return a stylesheet with a variable for each color.
     */
    @Override
    public String toString() {
        return getColors().entrySet().stream().map(color -> "  --%s: %s;\n".formatted(color.getKey(), color.getValue()))
                .collect(Collectors.joining("", ":root {\n", "  color-scheme: %s;\n}\n".formatted(isDark() ? "dark" : "light")));
    }

    // One of the two can be read on any color
    private static String getTextOn(String color) {
        return getContrast(color, WHITE) >= getContrast(color, BLACK) ? WHITE : BLACK;
    }

    private static double getContrast(String color, String other) {
        double first = getLuminance(color);
        double second = getLuminance(other);
        return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
    }

    // How bright a color looks, from 0 to 1, as WCAG measures it
    private static double getLuminance(String color) {
        double[] parts = IntStream.of(parse(color)).mapToDouble(part -> part / 255.0)
                .map(value -> value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4)).toArray();
        return 0.2126 * parts[0] + 0.7152 * parts[1] + 0.0722 * parts[2];
    }

    private static String mix(String color, String other, double share) {
        int[] from = parse(color);
        int[] to = parse(other);
        return IntStream.range(0, 3).mapToObj(i -> "%02x".formatted(Math.round(from[i] + (to[i] - from[i]) * share)))
                .collect(Collectors.joining("", "#", ""));
    }

    private static int[] parse(String color) {
        return IntStream.of(1, 3, 5).map(i -> Integer.parseInt(color.substring(i, i + 2), 16)).toArray();
    }

}
