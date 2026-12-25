package com.atw.modern.test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** sendon ADDRESS: Lunar hears that the server wants to send the player on, as if its message had just come. */
final class SendOn {
    private SendOn() {}

    static String ask(String address) throws Exception {
        Deque<Object> left = new ArrayDeque<>();
        Class.forName(System.getProperty("atw.lunar.registry")).getMethod("forEach", Consumer.class).invoke(null, (Consumer<Object>) left::add);
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        int depth = 20000;
        for (Object each; (each = left.poll()) != null && depth-- > 0;) {
            if (!seen.add(each)) continue;
            for (Method method : each.getClass().getDeclaredMethods()) {
                Class<?>[] takes = method.getParameterTypes();
                if (method.getReturnType() != void.class || takes.length != 1 || !takes[0].getSimpleName().equals("TransferRequest")) continue;
                Object made = takes[0].getMethod("newBuilder").invoke(null);
                made.getClass().getMethod("setServerIp", String.class).invoke(made, address);
                method.setAccessible(true);
                method.invoke(each, made.getClass().getMethod("build").invoke(made));
                return "asked";
            }
            try { if (each instanceof Iterable<?> all) for (Object one : all) if (one != null && one.getClass().getName().startsWith("com.moonsworth.")) left.add(one); }
            catch (RuntimeException closed) { /* Another one may have it. */ }
            for (Class<?> type = each.getClass(); type != null && type.getName().startsWith("com."); type = type.getSuperclass()) for (Field field : type.getDeclaredFields()) try {
                if (!Iterable.class.isAssignableFrom(field.getType()) && !Map.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                Object many = field.get(each);
                if (many instanceof Map<?, ?> map) many = map.values();
                if (many instanceof Iterable<?> all) for (Object one : all) if (one != null && one.getClass().getName().startsWith("com.moonsworth.")) left.add(one);
            } catch (ReflectiveOperationException | RuntimeException closed) { /* Another one may have it. */ }
        }
        return "not found";
    }
}
