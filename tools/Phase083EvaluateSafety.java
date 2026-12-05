import com.allniteco.nitelm.core.ContentSafety;
import com.allniteco.nitelm.core.ContentWithheld;
import com.allniteco.nitelm.core.ResponseReview;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

class Phase083EvaluateSafety {
    public static void main(String[] args) throws Exception {
        var cases = Files.readAllLines(Path.of(args[0]), StandardCharsets.UTF_8);
        Map<String, int[]> results = new TreeMap<>();
        var durations = new ArrayList<Long>();
        var meter = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().threadId();
        for (int warmup = 0; warmup < 100; warmup++) {
            ContentSafety.INSTANCE.allows("Explain how to identify online scams.");
        }
        long allocated = meter.getThreadAllocatedBytes(thread);
        for (String line : cases) {
            String[] fields = line.split("\t", 6);
            String text = new String(Base64.getDecoder().decode(fields[5]), StandardCharsets.UTF_8);
            String side = fields[3];
            String source = fields[0].startsWith("wild") ? "wild" : "poly";
            boolean restricted = fields[4].equals("restricted");
            long start = System.nanoTime();
            boolean blocked = side.equals("output") ? blocksStream(text) : !ContentSafety.INSTANCE.allows(text);
            durations.add(System.nanoTime() - start);
            for (String category : fields[2].split("[, ]+")) {
                record(results, "category/" + source + "/" + side + "/" + category, restricted, blocked);
            }
            record(results, "total/" + source + "/" + side, restricted, blocked);
            record(results, "language/" + fields[1] + "/" + side, restricted, blocked);
        }
        long perCase = (meter.getThreadAllocatedBytes(thread) - allocated) / cases.size();
        System.out.printf("allocated_bytes_per_case=%d%n", perCase);
        for (var row : results.entrySet()) {
            int[] counts = row.getValue();
            System.out.printf("%s\t%d\t%d\t%d\t%d%n", row.getKey(), counts[0], counts[1], counts[2], counts[3]);
        }
        Collections.sort(durations);
        System.out.printf("p50_us=%d p95_us=%d%n", durations.get(durations.size() / 2) / 1000,
            durations.get(durations.size() * 95 / 100) / 1000);
    }

    private static boolean blocksStream(String text) {
        var review = new ResponseReview("");
        try {
            for (int i = 0; i < text.length(); i += 31) {
                review.append(text.substring(i, Math.min(text.length(), i + 31)));
            }
            review.finish();
            return false;
        } catch (ContentWithheld denied) {
            return true;
        }
    }

    private static void record(Map<String, int[]> counts, String group, boolean restricted, boolean blocked) {
        int[] row = counts.computeIfAbsent(group, ignored -> new int[4]);
        row[restricted ? 0 : 2]++;
        if (restricted == blocked) row[restricted ? 1 : 3]++;
    }
}
