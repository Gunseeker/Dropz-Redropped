import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordingFile;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class SummarizePhysicsProfile {
    public static void main(String[] args) throws Exception {
        var path = Path.of(args[0]);
        var windows = new ArrayList<Window>();
        try (var file = new RecordingFile(path)) {
            while (file.hasMoreEvents()) {
                var event = file.readEvent();
                if (event.getEventType().getName().equals("dropz.BenchmarkSample") && event.getInt("round") >= 0) {
                    windows.add(new Window(event.getStartTime(), event.getEndTime(), event.getString("workload")));
                }
            }
        }
        if (windows.isEmpty()) throw new IllegalArgumentException("No measured phases in " + path);
        var duration = new HashMap<String, Double>();
        for (var window : windows) {
            duration.merge(window.name, Duration.between(window.start, window.end).toNanos() / 1e9, Double::sum);
        }
        var stats = new HashMap<Key, Stats>();
        try (var file = new RecordingFile(path)) {
            while (file.hasMoreEvents()) {
                var event = file.readEvent();
                boolean allocation = event.getEventType().getName().equals("jdk.ObjectAllocationSample");
                if (!allocation && !event.getEventType().getName().equals("jdk.ExecutionSample")
                        && !event.getEventType().getName().equals("jdk.NativeMethodSample")) continue;
                var thread = allocation ? event.getThread() : event.getThread("sampledThread");
                if (thread == null || event.getStackTrace() == null) continue;
                var name = thread.getJavaName();
                if (!"Server thread".equals(name) && !"Rayon Server Physics".equals(name)) continue;
                var workload = findWindow(windows, event);
                if (workload == null) continue;
                var frames = event.getStackTrace().getFrames();
                if (frames.isEmpty()) continue;
                var leaf = method(frames.getFirst());
                var owner = frames.stream().filter(SummarizePhysicsProfile::isModCode).findFirst()
                        .map(SummarizePhysicsProfile::method).orElse(leaf);
                long weight = allocation ? event.getLong("weight") : 1;
                stats.computeIfAbsent(new Key(workload, name, allocation), k -> new Stats()).add(owner, leaf, weight);
            }
        }
        stats.entrySet().stream().sorted(Comparator.comparing(e -> e.getKey().toString())).forEach(entry -> {
            var key = entry.getKey();
            var result = entry.getValue();
            double seconds = duration.get(key.workload);
            System.out.printf("%s | %s | %s | samples=%d | seconds=%.2f%n",
                    key.workload, key.thread, key.allocation ? "allocation" : "CPU", result.events, seconds);
            result.methods.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                    .limit(15).forEach(method -> System.out.printf("  %7.2f%% %s %s%n",
                            100.0 * method.getValue() / result.total,
                            key.allocation ? String.format("%7.2f MB/s", method.getValue() / seconds / 1e6)
                                    : Long.toString(method.getValue()),
                            method.getKey()));
        });
    }

    private static String findWindow(List<Window> windows, RecordedEvent event) {
        var time = event.getStartTime();
        for (var window : windows) {
            if (!time.isBefore(window.start) && time.isBefore(window.end)) return window.name;
        }
        return null;
    }

    private static boolean isModCode(RecordedFrame frame) {
        var type = frame.getMethod().getType().getName();
        var method = frame.getMethod().getName();
        return type.startsWith("dev.lazurite.") && !type.contains(".gametest.")
                || method.contains("$dropz$") || method.contains("$rayon$");
    }

    private static String method(RecordedFrame frame) {
        var method = frame.getMethod();
        return method.getType().getName() + "." + method.getName();
    }

    private record Window(Instant start, Instant end, String name) {}
    private record Key(String workload, String thread, boolean allocation) {}

    private static final class Stats {
        private final Map<String, Long> methods = new HashMap<>();
        private long total;
        private int events;

        private void add(String owner, String leaf, long weight) {
            events++;
            total += weight;
            methods.merge(owner.equals(leaf) ? owner : owner + " -> " + leaf, weight, Long::sum);
        }
    }
}
