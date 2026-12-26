package com.atw.measure;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.weavemc.api.Hook;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/**
 * Where the time of the player list goes, by clocks around the calls inside it, at the redraws of a running game. The clocks' own time is taken off. Needs -Datw.measure.list=true.
 * listclock NAME SECONDS.
 */
public final class ListClock {
    private static final String[] KINDS = {"order", "names", "widths", "finding the players", "text", "icons and backgrounds"};
    private static final long[] sum = new long[KINDS.length];
    private static final int[] calls = new int[KINDS.length];
    private static final List<double[]> LISTS = new ArrayList<double[]>();
    private static String name;
    private static long end, began, from;
    private static int now = -1, players;
    private static double pair;

    private ListClock() {}

    static boolean busy() { return name != null; }

    static void begin(String as, double seconds) {
        // What two clocks cost by themselves.
        double[] each = new double[21];
        for (int k = 0; k < each.length; k++) {
            long start = System.nanoTime();
            for (int i = 0; i < 20000; i++) { in(0); out(); }
            each[k] = (System.nanoTime() - start) / 20000.0;
        }
        Arrays.sort(each);
        pair = each[10];
        LISTS.clear();
        end = System.nanoTime() + (long) (seconds * 1e9);
        name = as;
    }

    static void swap() {
        if (name == null || System.nanoTime() < end) return;
        String as = name;
        name = null;
        if (LISTS.isEmpty()) { Measure.say("ERROR listclock: no list was drawn"); return; }
        StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "LISTCLOCK %s: %d redraws, %d players, a pair of clocks %.0f ns; middle and nine in ten in ms:", as, LISTS.size(), players, pair));
        for (int kind = 0; kind <= KINDS.length + 1; kind++) {
            double[] all = new double[LISTS.size()];
            for (int i = 0; i < all.length; i++) all[i] = LISTS.get(i)[kind];
            Arrays.sort(all);
            line.append(String.format(Locale.ROOT, " %s %.3f (%.3f);", kind < KINDS.length ? KINDS[kind] : kind == KINDS.length ? "the rest" : "ALL", all[all.length / 2], all[all.length * 9 / 10]));
        }
        Measure.say(line.toString());
    }

    public static void start() {
        Arrays.fill(sum, 0);
        Arrays.fill(calls, 0);
        now = -1;
        began = System.nanoTime();
    }

    public static void stop() {
        if (began == 0) return;
        double all = System.nanoTime() - began, known = 0;
        began = 0;
        if (name == null) return;
        double[] one = new double[KINDS.length + 2];
        for (int i = 0; i < KINDS.length; i++) {
            // One of the two clocks lies inside, about half of the pair.
            one[i] = Math.max(0, sum[i] - calls[i] * pair / 2) / 1e6;
            known += one[i];
            all -= calls[i] * pair;
        }
        one[KINDS.length + 1] = all / 1e6;
        one[KINDS.length] = all / 1e6 - known;
        players = calls[1] / 2;
        LISTS.add(one);
    }

    public static void in(int kind) {
        now = kind;
        from = System.nanoTime();
    }

    public static void out() {
        long to = System.nanoTime();
        sum[now] += to - from;
        calls[now]++;
    }

    public static final class Hooks extends Hook implements Opcodes {
        private static final String LIST = "net/minecraft/client/gui/GuiPlayerTabOverlay", OURS = "com/atw/measure/ListClock";

        public Hooks() { super(LIST); }

        @Override public void transform(@NotNull ClassNode node, @NotNull AssemblerConfig cfg) {
            if (!Boolean.getBoolean("atw.measure.list")) return;
            int found = 0;
            for (MethodNode method : node.methods) {
                if (!(method.name.equals("renderPlayerlist") || method.name.endsWith("$renderPlayerlist")) || !method.desc.endsWith(")V")) continue;
                for (AbstractInsnNode insn : method.instructions.toArray()) {
                    if (insn.getOpcode() == RETURN) method.instructions.insertBefore(insn, call("stop", "()V"));
                    if (!(insn instanceof MethodInsnNode)) continue;
                    int kind = kind((MethodInsnNode) insn);
                    if (kind < 0) continue;
                    method.instructions.insertBefore(insn, new InsnNode(ICONST_0 + kind));
                    method.instructions.insertBefore(insn, call("in", "(I)V"));
                    method.instructions.insert(insn, call("out", "()V"));
                    found++;
                }
                method.instructions.insert(call("start", "()V"));
                method.maxStack += 2;
            }
            System.out.println("[ATWMEASURE] the list has clocks at " + found + " places");
        }

        private static int kind(MethodInsnNode call) {
            String name = call.name;
            if (name.endsWith("render$getPlayerInfo") || name.equals("sortedCopy")) return 0;
            if (name.contains("onGetPlayerName") || name.equals("getPlayerName")) return 1;
            if (name.endsWith("onGetStringWidth") || name.equals("getStringWidth") || name.equals("listFormattedStringToWidth")) return 2;
            if (name.equals("getPlayerEntityByUUID")) return 3;
            if (name.endsWith("onDrawString") || name.startsWith("drawString")) return 4;
            if (name.contains("render$fill") || name.equals("drawRect") || name.equals("drawPing") || name.equals("drawScoreboardValues") || name.equals("drawScaledCustomSizeModalRect") || name.equals("bindTexture")
                    || call.owner.endsWith("/ListIcons") && !name.equals("begin")) return 5;
            return -1;
        }

        private static MethodInsnNode call(String name, String desc) { return new MethodInsnNode(INVOKESTATIC, OURS, name, desc, false); }
    }
}
