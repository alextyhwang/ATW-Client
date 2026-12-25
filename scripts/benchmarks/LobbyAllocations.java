import java.nio.file.Path;
import java.util.*;
import jdk.jfr.consumer.*;

/** LobbyAllocations.java FILE: who made the garbage of a recorded round, by the first method that is Minecraft's, Lunar's or ours, and the thread. */
public class LobbyAllocations {
    public static void main(String[] args) throws Exception {
        Map<String, Long> places = new HashMap<>(), threads = new HashMap<>();
        Set<String> seen = new HashSet<>();
        long all = 0;
        try (RecordingFile file = new RecordingFile(Path.of(args[0]))) {
            while (file.hasMoreEvents()) {
                RecordedEvent event = file.readEvent();
                if (!event.getEventType().getName().equals("jdk.ObjectAllocationSample") || event.getStackTrace() == null) continue;
                String thread = event.getThread() == null || event.getThread().getJavaName() == null ? "?" : event.getThread().getJavaName();
                // A thread's first sample stands for everything since the thread began.
                if (seen.add(thread)) continue;
                long weight = event.getLong("weight");
                String maker = "", path = "";
                int depth = 0;
                for (RecordedFrame frame : event.getStackTrace().getFrames()) {
                    String type = frame.getMethod().getType().getName();
                    if (type.startsWith("java.") || type.startsWith("jdk.") || type.startsWith("sun.")) continue;
                    String name = type.substring(type.lastIndexOf('.') + 1) + "." + frame.getMethod().getName();
                    if (depth++ == 0) maker = name; else if (depth <= 4) path += " < " + name;
                }
                all += weight;
                threads.merge(thread, weight, Long::sum);
                places.merge(maker + path + "  (" + event.getClass("objectClass").getName() + ")", weight, Long::sum);
            }
        }
        long total = Math.max(1, all);
        System.out.println("Garbage by thread:");
        top(threads, 6, total);
        System.out.println("By place:");
        top(places, 30, total);
    }

    private static void top(Map<String, Long> all, int many, long total) {
        all.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(many).forEach(e -> System.out.printf(Locale.ROOT, "  %5.1f %%  %s%n", 100.0 * e.getValue() / total, e.getKey()));
    }
}
