package io.spring.initializr.generator.project;

import java.util.Base64;
import java.util.Map;

/**
 * The picture in the navigation bar of the pages.
 *
 * @param extension the one of its file, without a dot
 * @param content   the bytes of its file
 */
public record Logo(String extension, byte[] content) {

    private static final int MAX_LENGTH = 2_000_000;

    private static final Map<String, String> EXTENSIONS = Map.of("data:image/png;base64", "png",
            "data:image/svg+xml;base64", "svg");

    /**
     * Read a logo that is written as a {@code data:} URL.
     * @throws IllegalArgumentException if it isn't one, with a message that says why
     */
    public static Logo of(String url) {
        if (url.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("The logo is too large, it can have up to 1.5 MB");
        }
        int comma = url.indexOf(',');
        String extension = EXTENSIONS.get(url.substring(0, Math.max(comma, 0)));
        if (extension == null) {
            throw new IllegalArgumentException("The logo has to be a PNG or an SVG, written like 'data:image/png;base64,...'");
        }
        try {
            return new Logo(extension, Base64.getDecoder().decode(url.substring(comma + 1)));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("The logo is not valid base64", ex);
        }
    }

}
