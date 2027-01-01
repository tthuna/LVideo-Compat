package linermod.videos;

import java.nio.charset.StandardCharsets;

final class NamesTest {
    public static void main(String[] args) {
        same(Names.stored(5, 1, "a/b: c.mp4"), "0000000000005-001_a b  c.mp4");
        same(Names.stored(5, 0, null), "0000000000005-000_video");
        same(Names.stored(5, 0, "../../x.mp4"), "0000000000005-000_.. .. x.mp4");
        same(Names.title(Names.stored(5, 0, "my_clip v1.2.mp4")), "my_clip v1.2");
        String japanese = Names.stored(5, 0, "あ".repeat(300) + ".mp4") + ".jpg";
        check(japanese.getBytes(StandardCharsets.UTF_8).length <= 255, "file name too long");
        String emoji = Names.stored(5, 0, "a" + "💗".repeat(100) + ".mp4");
        check(!emoji.matches(".*[\\uD800-\\uDBFF](?![\\uDC00-\\uDFFF]).*"), "emoji cut in half");
        check(Names.stored(5, 9, "z").compareTo(Names.stored(5, 10, "a")) < 0, "import order");
        same(Names.time(75_400), "1:15");
        System.out.println("Names: ok");
    }

    private static void same(String actual, String expected) {
        check(actual.equals(expected), actual + " != " + expected);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
