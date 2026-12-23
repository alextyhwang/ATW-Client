package net.fabricmc.loader.atw;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.*;

/** Lambdas written out as classes must do what Java's own do. Run by test_start_patch.py. */
public final class LambdasTest {
    interface Hidden<T> { T get(T in); }
    public interface Numbers { long sum(int a, long b, double c, byte d); }
    public interface Shape {
        default Supplier<String> named() { return () -> "shape " + secret(3); }
        private String secret(int n) { return "s" + n; }
        static IntFunction<String> plain() { return n -> "plain " + n; }
    }

    public static class Parent {
        protected String word() { return "parent"; }
        private String lambda() { return "p"; }
        public Supplier<String> own() { return () -> lambda() + word(); }
        public Supplier<String> direct() { return this::word; }
    }

    public static class Child extends Parent {
        private int count;
        private Child(int count) { this.count = count; }
        public Child() { this(1); }
        @Override protected String word() { return "child" + count; }
        private String lambda() { return "c"; }
        @Override public Supplier<String> own() { return () -> lambda() + super.word() + word(); }
        private static String join(Object a, Object b) { return a + "|" + b; }
        private String mine(String a) { return a + count; }

        public List<Object> all() {
            List<Object> out = new ArrayList<>();
            int two = 2; long big = 1L << 40; double half = 0.5; String text = "text"; boolean yes = true; char letter = 'x';
            Runnable adds = () -> count += two;
            adds.run();
            Function<String, Integer> length = String::length;
            Function<Integer, String> of = Integer::toHexString;
            ToIntFunction<Integer> open = Integer::intValue;
            IntFunction<Object> boxed = n -> n;
            BiFunction<Object, Object, String> joined = Child::join;
            UnaryOperator<String> bound = this::mine;
            Supplier<List<String>> fresh = ArrayList::new;
            IntFunction<Child> made = Child::new;
            IntFunction<int[]> array = int[]::new;
            Numbers numbers = (a, b, c, d) -> (long) (a + b + c + d + big + half);
            Hidden<String> hidden = in -> in + text + yes + letter;
            Predicate<String> empty = String::isEmpty, not = empty.negate();
            BooleanSupplier flag = () -> yes;
            Consumer<List<String>> drops = list -> list.add("dropped");
            Consumer<String> ignored = List.of("a")::contains;
            Callback thrown = () -> { throw new IllegalStateException("thrown"); };
            out.add(count); out.add(length.apply("four")); out.add(of.apply(255)); out.add(open.applyAsInt(7)); out.add(boxed.apply(9)); out.add(joined.apply(1, null));
            out.add(bound.apply("b")); out.add(fresh.get().size()); out.add(made.apply(5).word()); out.add(array.apply(3).length); out.add(numbers.sum(1, 2L, 3.5, (byte) 4));
            out.add(hidden.get("h")); out.add(empty.test("") + "" + not.test("")); out.add(flag.getAsBoolean());
            List<String> list = fresh.get(); drops.accept(list); ignored.accept("a"); out.add(list);
            try { thrown.run(); } catch (IllegalStateException e) { out.add(e.getMessage()); }
            out.add(own().get()); out.add(new Parent().own().get()); out.add(super.own().get()); out.add(direct().get());
            out.add(new Shape() {}.named().get()); out.add(Shape.plain().apply(4)); out.add(same() == same()); out.add(held(1) == held(1));
            try { ((Function) length).apply(5); } catch (ClassCastException e) { out.add("cast"); }
            Object saved = (Runnable & java.io.Serializable) () -> {};
            out.add(saved instanceof java.io.Serializable);
            return out;
        }

        private static Supplier<String> same() { return () -> "same"; }
        private static Supplier<String> held(int n) { return () -> "held" + n; }
    }

    public interface Callback { void run(); }

    static final class Loader extends ClassLoader {
        final Map<String, byte[]> classes;
        Loader(Map<String, byte[]> classes) {
            super(LambdasTest.class.getClassLoader());
            this.classes = classes;
        }
        @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            byte[] type = classes.get(name);
            if (type == null) return super.loadClass(name, resolve);
            Class<?> old = findLoadedClass(name);
            return old != null ? old : defineClass(name, type, 0, type.length);
        }
    }

    public static void main(String[] args) throws Exception {
        Map<String, byte[]> classes = new HashMap<>();
        String base = LambdasTest.class.getName();
        for (String name : List.of("$Hidden", "$Numbers", "$Shape", "$Parent", "$Child", "$Callback", "$Child$1", ""))
            try (InputStream in = LambdasTest.class.getResourceAsStream("LambdasTest" + name + ".class")) {
                classes.put(base + name, in.readAllBytes());
            }
        Map<String, byte[]> made = Lambdas.writeOut(classes, classes.keySet());
        Map<String, byte[]> next = new HashMap<>(classes);
        next.putAll(made);
        String before = said(new Loader(classes)), after = said(new Loader(next));
        if (!before.equals(after)) throw new AssertionError("\nJava: " + before + "\nours: " + after);
        long fresh = made.keySet().stream().filter(name -> name.contains(Lambdas.MARK)).count();
        // Of Child's lambdas only the array and the serializable one stay.
        if (fresh < 24) throw new AssertionError("only " + fresh + " written out");
        System.out.println("lambdas ok, " + fresh + " written out");
    }

    private static String said(ClassLoader loader) throws Exception {
        Class<?> child = loader.loadClass(LambdasTest.class.getName() + "$Child");
        return child.getMethod("all").invoke(child.getConstructor().newInstance()).toString();
    }
}
