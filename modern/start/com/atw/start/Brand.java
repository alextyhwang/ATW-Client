package com.atw.start;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * ATW's logo and name in Lunar's own menus. Only pictures and words a player reads change; names of classes, addresses
 * and everything about accounts stay. scripts/patch_lunar_branding.py does the same to the files of 1.8.9 when a package is
 * built, and scripts/tests/test_setup.py holds the two together. The pictures come from there too, one for each size
 * (modern/build.py): logo/WxH.png, and hat/WxH.png for the empty seasonal ones.
 */
final class Brand {
    private static final Pattern SIGNED = Pattern.compile("META-INF/[^/]+\\.(SF|RSA|DSA|EC)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SEASONAL = Pattern.compile("(?:star_\\d|hat)\\.png$|/anniversary/big-");
    /** Lunar's moon and name outside its folder of logos. */
    private static final Pattern MARKS = Pattern.compile("assets/lunar/icons/(?:moon-64\\.png|mainmenu/(?:logo\\.svg|easter_eggs/lunar-client\\.png|april_fools/lunar-bedrock\\.png|anniversary/big-[a-z]+-moon[^/]*\\.png))");
    /** A picture named like a logo that is none: Discord's, the diamonds of an old theme and two sheets of buttons. */
    private static final Pattern OTHERS = Pattern.compile("discord-logo|icons/stars/lunar_32x32|replaymod/gui_");
    private static final Pattern SUSPECT = Pattern.compile("(?:logo|moon|lunar)[^/]*\\.(?:png|svg|jpe?g|webp)$", Pattern.CASE_INSENSITIVE);
    /** LUNAR-SHADER-DEFINITION-MARKER is no name: Lunar puts the head of a shader in its place. */
    private static final Pattern WORD = Pattern.compile("(?<![A-Za-z0-9_./])(?:Lunar|LUNAR(?!-[A-Z]))(?![A-Za-z0-9_])");
    /** What Lunar writes on the F3 screen, such as "[LC Turbo Entities] Render Types: 3". */
    private static final Pattern OWN_LINES = Pattern.compile("^\\[LC (?=Turbo |Async |JIT\\])");
    private static final String MENU = "com/moonsworth/lunar/client/HIRRCHIIOIHCIOHCHHOHHHHHOCRIRI/";

    private Brand() {}

    static void jar(Path from, Path to) throws IOException {
        PackedJar jar = new PackedJar(from);
        if (jar.entries.keySet().stream().anyMatch(name -> SIGNED.matcher(name).matches())) throw new IOException("Refusing to alter a signed jar: " + from.getFileName());
        Map<String, byte[]> changed = new TreeMap<>();
        try {
            jar.entries.values().parallelStream().forEach(entry -> {
                try {
                    byte[] ours = change(jar, entry);
                    if (ours != null) synchronized (changed) { changed.put(entry.name(), ours); }
                } catch (IOException failed) {
                    throw new UncheckedIOException(failed);
                }
            });
        } catch (UncheckedIOException failed) {
            throw failed.getCause();
        }
        jar.write(to, changed);
        System.out.println("ATW branding: " + changed.size() + " files in " + from.getFileName());
    }

    /** What an entry becomes, or null if it stays. */
    private static byte[] change(PackedJar jar, PackedJar.Entry entry) throws IOException {
        String name = entry.name();
        byte[] own = ours("overrides/" + name);
        if (own != null) return own;
        boolean logo = name.startsWith("assets/lunar/logo/") || name.startsWith("assets/lunar/animatedlogo/")
            || name.equals("assets/lunar/icons/assets/logo-22x22.png") || name.equals("assets/lunar/icons/auth/icon.png") || MARKS.matcher(name).matches();
        if (logo && name.endsWith(".png")) {
            ByteBuffer picture = ByteBuffer.wrap(jar.read(entry));
            String size = picture.getInt(16) + "x" + picture.getInt(20) + ".png";
            byte[] ours = ours((SEASONAL.matcher(name).find() ? "hat/" : "logo/") + size);
            if (ours == null) throw new IOException("Lunar has a logo of a new size, " + size + ": " + name);
            return ours;
        }
        if (logo && name.endsWith(".svg")) return ours("logo/atw.svg");
        if (name.startsWith("assets/lunar/") && SUSPECT.matcher(name).find() && !OTHERS.matcher(name).find()) throw new IOException("Lunar has another logo, which would be shown: " + name);
        if (name.startsWith("lang/lunar/") && name.endsWith(".json")) return words(jar.read(entry));
        if (name.startsWith("com/moonsworth/lunar/") && name.endsWith(".class")) return type(jar.read(entry), name.startsWith(MENU));
        return null;
    }

    private static byte[] ours(String name) throws IOException {
        try (InputStream in = Brand.class.getResourceAsStream("/brand/" + name)) {
            return in == null ? null : in.readAllBytes();
        }
    }

    /** The texts in the constant pool of a class. menu: a class that may draw LUNAR and CLIENT as two words. */
    static byte[] type(byte[] data, boolean menu) throws IOException {
        String text = new String(data, StandardCharsets.ISO_8859_1);
        if (!text.contains("Lunar") && !text.contains("LUNAR") && !text.contains("[LC ")) return null;
        ByteBuffer in = ByteBuffer.wrap(data);
        if (data.length < 10 || in.getInt(0) != 0xcafebabe) throw new IOException("Not a class");
        menu &= text.contains("\0\6CLIENT");
        StringBuilder out = new StringBuilder(data.length).append(text, 0, 10);
        int at = 10;
        boolean changed = false;
        for (int index = 1, count = in.getShort(8) & 0xffff; index < count; index++) {
            int tag = data[at];
            if (tag == 1) {
                int size = in.getShort(at + 1) & 0xffff;
                String value = text.substring(at + 3, at + 3 + size), ours = word(value, menu);
                changed |= !ours.equals(value);
                out.append((char) 1).append((char) (ours.length() >> 8)).append((char) (ours.length() & 0xff)).append(ours);
                at += 3 + size;
                continue;
            }
            int size = switch (tag) {
                case 3, 4, 9, 10, 11, 12, 17, 18 -> 4;
                case 5, 6 -> 8;
                case 7, 8, 16, 19, 20 -> 2;
                case 15 -> 3;
                default -> throw new IOException("An unknown constant: " + tag);
            };
            out.append(text, at, at + 1 + size);
            at += 1 + size;
            if (size == 8) index++;
        }
        return changed ? out.append(text, at, text.length()).toString().getBytes(StandardCharsets.ISO_8859_1) : null;
    }

    private static String word(String value, boolean menu) {
        if (menu && value.equals("LUNAR")) return "ATW";
        if (value.startsWith("[LC ")) return OWN_LINES.matcher(value).replaceFirst("[");
        if (!value.contains("Lunar") && !value.contains("LUNAR")) return value;
        String ours = value.replace("Lunar Client", "ATW Client").replace("LUNAR CLIENT", "ATW CLIENT").replace("Lunar client", "ATW Client");
        return value.contains(" ") ? WORD.matcher(ours).replaceAll("ATW") : ours;
    }

    // ---- translations

    /** A file of texts with our name in its values, written the way Python's json does with two spaces. Null if nothing changes. */
    static byte[] words(byte[] json) throws IOException {
        Texts texts = new Texts(new String(json, StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder(json.length);
        try {
            texts.space();
            texts.write(texts.value(), "\n", out);
        } catch (IndexOutOfBoundsException cut) {
            throw new IOException("A file of texts ends too early");
        }
        return texts.changed ? out.append('\n').toString().getBytes(StandardCharsets.UTF_8) : null;
    }

    private static final class Texts {
        /** Numbers, true, false and null, as they stand. */
        private record Plain(String text) {}

        private final String in;
        private int at;
        private boolean changed;

        Texts(String in) {
            this.in = in;
        }

        private void space() {
            while (at < in.length() && " \t\r\n".indexOf(in.charAt(at)) >= 0) at++;
        }

        private boolean next(char wanted) {
            space();
            if (in.charAt(at) != wanted) return false;
            at++;
            space();
            return true;
        }

        private Object value() throws IOException {
            if (in.charAt(at) == '"') {
                String text = string(), ours = WORD.matcher(text).replaceAll("ATW");
                changed |= !ours.equals(text);
                return ours;
            }
            if (next('{')) {
                Map<String, Object> all = new java.util.LinkedHashMap<>();
                if (next('}')) return all;
                do {
                    String key = string();
                    if (!next(':')) throw new IOException("A file of texts is damaged");
                    all.put(key, value());
                } while (next(','));
                if (!next('}')) throw new IOException("A file of texts is damaged");
                return all;
            }
            if (next('[')) {
                List<Object> all = new ArrayList<>();
                if (next(']')) return all;
                do all.add(value()); while (next(','));
                if (!next(']')) throw new IOException("A file of texts is damaged");
                return all;
            }
            int start = at;
            while (at < in.length() && ",]} \t\r\n".indexOf(in.charAt(at)) < 0) at++;
            return new Plain(in.substring(start, at));
        }

        private String string() throws IOException {
            if (in.charAt(at++) != '"') throw new IOException("A file of texts is damaged");
            StringBuilder out = new StringBuilder();
            for (char c; (c = in.charAt(at++)) != '"';) {
                if (c == '\\') {
                    c = in.charAt(at++);
                    if (c == 'u') {
                        c = (char) Integer.parseInt(in.substring(at, at + 4), 16);
                        at += 4;
                    } else if ("bfnrt".indexOf(c) >= 0) {
                        c = "\b\f\n\r\t".charAt("bfnrt".indexOf(c));
                    }
                }
                out.append(c);
            }
            return out.toString();
        }

        private void write(Object value, String line, StringBuilder out) {
            if (value instanceof String text) {
                quote(text, out);
            } else if (value instanceof Map<?, ?> all) {
                out.append('{');
                String between = "";
                for (Map.Entry<?, ?> each : all.entrySet()) {
                    out.append(between).append(line).append("  ");
                    quote((String) each.getKey(), out);
                    out.append(": ");
                    write(each.getValue(), line + "  ", out);
                    between = ",";
                }
                out.append(all.isEmpty() ? "" : line).append('}');
            } else if (value instanceof List<?> all) {
                out.append('[');
                String between = "";
                for (Object each : all) {
                    out.append(between).append(line).append("  ");
                    write(each, line + "  ", out);
                    between = ",";
                }
                out.append(all.isEmpty() ? "" : line).append(']');
            } else {
                out.append(((Plain) value).text);
            }
        }

        private static void quote(String text, StringBuilder out) {
            out.append('"');
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                int known = "\"\\\b\f\n\r\t".indexOf(c);
                if (known >= 0) out.append('\\').append("\"\\bfnrt".charAt(known));
                else if (c < ' ') out.append(String.format("\\u%04x", (int) c));
                else out.append(c);
            }
            out.append('"');
        }
    }
}
