package ir.aturzone.dshremote;

/** File names for downloads. Uses no Android classes so that it can be tested on a plain JVM. */
final class FileNames {
    private static final int MAX_LENGTH = 120;

    private FileNames() {}

    /** Turn a page-supplied name into one path segment without control or direction characters. */
    static String safe(String name, String fallback) {
        String value = name == null ? "" : name
                .replaceAll("[\\u0000-\\u001F\\u007F\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]", "")
                .replaceAll("[\\\\/:*?\"<>|]", "_")
                .replaceAll("^[.\\s]+|[.\\s]+$", "");
        if (value.isEmpty()) return fallback;
        if (value.length() <= MAX_LENGTH) return value;
        String extension = extension(value);
        String suffix = extension.isEmpty() ? "" : "." + extension;
        int end = MAX_LENGTH - suffix.length();
        if (Character.isHighSurrogate(value.charAt(end - 1))) end--;
        return value.substring(0, end) + suffix;
    }

    /** Extension without the dot, or an empty string when the name has no usable one. */
    static String extension(String name) {
        int dot = name.lastIndexOf('.');
        String extension = dot <= 0 ? "" : name.substring(dot + 1);
        return extension.matches("[A-Za-z0-9]{1,16}") ? extension : "";
    }
}
