package linermod.videos;

/** File naming of the library: "<import time>-<index>_<original name>". */
final class Names {
    // file names stop at 255 bytes and a Japanese character takes 3
    private static final int MAX_LENGTH = 60;

    private Names() {}

    static String stored(long time, int index, String original) {
        String name = original == null ? "" : original.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").trim();
        if (name.isEmpty()) name = "video";
        int dot = name.lastIndexOf('.');
        String extension = dot > 0 && name.length() - dot <= 6 ? name.substring(dot) : "";
        String base = name.substring(0, name.length() - extension.length());
        int end = Math.min(base.length(), MAX_LENGTH);
        // never cut an emoji in half
        if (end < base.length() && Character.isHighSurrogate(base.charAt(end - 1))) end--;
        return String.format(java.util.Locale.ROOT, "%013d-%03d_%s%s", time, index, base.substring(0, end), extension);
    }

    static String title(String stored) {
        String name = stored.substring(stored.indexOf('_') + 1);
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    static String time(long ms) {
        long seconds = Math.max(0, ms) / 1000;
        return String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }
}
