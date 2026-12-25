package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * What Lunar wants to ask the player, for both games. All its questions are one window with a title, up to two lines, two buttons and what is told the answer.
 * Its names change with every build, so it is known by what it holds: one Consumer, one Supplier of its lines, one path into its words, three lists of values for them.
 */
record Question(String title, List<String> lines, String no, String yes, Consumer<Object> answer) {
    private static final String[] PARTS = {"warning", "lineOne", "lineTwo"};

    /** Null for anything else. */
    static Question of(Object asked) {
        if (asked == null) return null;
        for (Class<?> type = asked.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            Field answer = null, lines = null, path = null;
            List<Field> values = new ArrayList<>();
            boolean once = true;
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                Class<?> kind = field.getType();
                if (kind == Consumer.class) { once &= answer == null; answer = field; }
                else if (kind == Supplier.class) { once &= lines == null; lines = field; }
                else if (kind == String.class) { once &= path == null; path = field; }
                else if (kind == Object[].class) values.add(field);
            }
            if (once && answer != null && lines != null && path != null && values.size() == 3) return read(asked, answer, lines, path, values);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static Question read(Object asked, Field answer, Field lines, Field path, List<Field> values) {
        Consumer<Object> told = null;
        List<String> said = new ArrayList<>();
        try {
            told = (Consumer<Object>) get(answer, asked);
            String server = server(told);
            if (server != null) return new Question(server, List.of("Another server wants you to join"), "Stay", "Join", told);
            Supplier<String[]> own = (Supplier<String[]>) get(lines, asked);
            if (own != null) for (String line : own.get()) add(said, line);
            else for (int i = 0; i < PARTS.length; i++) add(said, words(asked, PARTS[i], (Object[]) get(values.get(i), asked)));
        } catch (ReflectiveOperationException | RuntimeException changed) { ATWRebrand.log("A question of Lunar's without its words: " + changed); }
        if (told == null) told = nobody -> { };
        // "WARNING!" alone says nothing.
        if (said.size() > 1 && said.get(0).matches("(?i)warning\\W*")) said.remove(0);
        String title = said.isEmpty() ? "Are you sure?" : said.remove(0);
        return new Question(title, List.copyOf(said), "Cancel", "Continue", told);
    }

    private static Object get(Field field, Object of) throws IllegalAccessException {
        field.setAccessible(true);
        return field.get(of);
    }

    private static void add(List<String> said, String line) {
        if (line != null && !line.isBlank()) said.add(Offered.plain(line.replaceAll("\u00A7.", "").trim()));
    }

    /** Lunar's words for a part, or null where it has none. */
    private static String words(Object asked, String part, Object[] values) throws ReflectiveOperationException {
        for (Method method : asked.getClass().getMethods())
            if (method.getName().equals("get") && method.getReturnType() == String.class && method.getParameterCount() == 2 && method.getParameterTypes()[0] == String.class && method.getParameterTypes()[1] == Object[].class) {
                method.setAccessible(true);
                String said = (String) method.invoke(asked, part, values == null ? new Object[0] : values);
                return said == null || said.contains(part) ? null : said;
            }
        return null;
    }

    /** The address a server wants to send the player to, when that is the question. The answer holds the request itself; its message keeps its names. */
    private static String server(Object answer) throws ReflectiveOperationException {
        if (answer == null) return null;
        for (Field field : answer.getClass().getDeclaredFields()) if (field.getType().getSimpleName().equals("TransferRequest")) {
            Object request = get(field, answer);
            return request == null ? null : String.valueOf(request.getClass().getMethod("getServerIp").invoke(request)).trim();
        }
        return null;
    }
}
